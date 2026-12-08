package com.makeopenfedora.backend;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
public class CourseService {
    private final CourseRepository courses;
    private final CourseMembershipRepository memberships;
    private final UserRepository users;

    CourseService(CourseRepository courses, CourseMembershipRepository memberships, UserRepository users) {
        this.courses = courses;
        this.memberships = memberships;
        this.users = users;
    }

    @Transactional(readOnly = true)
    public List<CourseView> list(long userId) {
        return memberships.findByUserIdOrderByCourseNameAscCourseIdAsc(userId).stream()
                .map(membership -> CourseView.from(membership.getCourse(), membership.getRole()))
                .toList();
    }

    @Transactional
    public CourseView create(long userId, boolean canCreate, String name, String code) {
        if (!canCreate) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Course creation requires instructor authorization.");
        }
        String courseName = name == null ? "" : name.strip();
        if (courseName.isBlank() || courseName.length() > 255 || courseName.indexOf(0) >= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter a course name of 1 to 255 characters.");
        }
        String classCode = normalizeCode(code);
        if (courses.existsByClassCode(classCode)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This class code is already in use.");
        }
        Course course = courses.save(new Course(courseName, classCode));
        memberships.save(new CourseMembership(users.getReferenceById(userId), course, CourseRole.INSTRUCTOR));
        return CourseView.from(course, CourseRole.INSTRUCTOR);
    }

    @Transactional
    public CourseView join(long userId, String code) {
        Course course = courses.findByClassCode(normalizeCode(code))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Class code was not found."));
        if (course.isArchived()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This course is archived.");
        }
        if (memberships.existsById(new CourseMembership.Key(userId, course.getId()))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "You already belong to this course.");
        }
        memberships.save(new CourseMembership(users.getReferenceById(userId), course, CourseRole.STUDENT));
        return CourseView.from(course, CourseRole.STUDENT);
    }

    @Transactional
    public CourseView setArchived(long userId, long courseId, boolean archived) {
        requireInstructor(userId, courseId);
        Course course = lockCourse(courseId);
        course.setArchived(archived);
        return CourseView.from(course, CourseRole.INSTRUCTOR);
    }

    @Transactional(readOnly = true)
    public List<Member> roster(long instructorId, long courseId) {
        requireInstructor(instructorId, courseId);
        return memberships.findByCourseIdOrderByUserNameAscUserIdAsc(courseId).stream()
                .map(membership -> {
                    User user = membership.getUser();
                    return new Member(user.getId(), user.getName(), user.getEmail(), user.getStudentId(),
                            membership.getRole());
                })
                .toList();
    }

    @Transactional
    public ImportResult importRoster(long instructorId, long courseId, MultipartFile file) {
        requireInstructor(instructorId, courseId);
        Course course = lockCourse(courseId);
        if (course.isArchived()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This course is archived.");
        }

        StudentCsv.ParsedRoster csv = StudentCsv.read(file);
        Map<String, StudentCsv.Row> byEmail = new LinkedHashMap<>();
        Map<String, String> emailByStudentId = new LinkedHashMap<>();
        List<String> errors = new ArrayList<>(csv.errors());
        for (StudentCsv.Row row : csv.rows()) {
            User user = row.user();
            String studentId = user.getStudentId();
            StudentCsv.Row previous = byEmail.putIfAbsent(user.getEmail(), row);
            if (studentId == null) {
                continue;
            }
            String claimedEmail = emailByStudentId.putIfAbsent(studentId, user.getEmail());
            if (claimedEmail != null && !claimedEmail.equals(user.getEmail())) {
                errors.add(row.context() + "student ID is paired with another email in this file");
            } else if (previous != null && previous.user().getStudentId() == null) {
                byEmail.put(user.getEmail(), row);
            } else if (previous != null && !studentId.equals(previous.user().getStudentId())) {
                errors.add(row.context() + "email is paired with another student ID in this file");
            }
        }
        if (!errors.isEmpty()) {
            return new ImportResult(0, 0, errors);
        }

        List<User> resolved = new ArrayList<>();
        for (StudentCsv.Row row : byEmail.values()) {
            User input = row.user();
            User existing = users.findByEmail(input.getEmail()).orElse(null);
            String studentId = input.getStudentId();
            if (studentId != null) {
                User idMatch = users.findByStudentId(studentId).orElse(null);
                if ((idMatch != null && !idMatch.getEmail().equals(input.getEmail()))
                        || (existing != null && existing.getStudentId() != null
                            && !studentId.equals(existing.getStudentId()))) {
                    errors.add(row.context() + "email and student ID conflict with an existing user");
                    continue;
                }
            }
            resolved.add(existing == null ? input : existing);
        }
        if (!errors.isEmpty()) {
            return new ImportResult(0, 0, errors);
        }

        int enrolled = 0;
        for (User user : resolved) {
            User saved = user.getId() == null ? users.save(user) : user;
            if (memberships.existsById(new CourseMembership.Key(saved.getId(), courseId))) {
                continue;
            }
            memberships.save(new CourseMembership(saved, course, CourseRole.STUDENT));
            enrolled++;
        }
        return new ImportResult(enrolled, csv.rows().size() - enrolled, List.of());
    }

    private void requireInstructor(long userId, long courseId) {
        if (!memberships.existsByUserIdAndCourseIdAndRole(userId, courseId, CourseRole.INSTRUCTOR)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only this course's instructors can perform this action.");
        }
    }

    public record Member(long id, String name, String email, String studentId, CourseRole role) {
    }

    public record ImportResult(int enrolled, int skipped, List<String> invalidRecords) {
    }

    private Course lockCourse(long courseId) {
        return courses.findForUpdateById(courseId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Course not found."));
    }

    private static String normalizeCode(String code) {
        String stripped = code == null ? "" : code.strip();
        if (!stripped.matches("[A-Za-z0-9_-]{1,50}")) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Use 1 to 50 letters, digits, hyphens, or underscores for the class code.");
        }
        return stripped.toUpperCase(Locale.ROOT);
    }

    public record CourseView(long id, String name, String classCode, boolean archived, CourseRole role) {
        static CourseView from(Course course, CourseRole role) {
            return new CourseView(course.getId(), course.getName(), course.getClassCode(), course.isArchived(), role);
        }
    }
}
