package com.makeopenfedora.backend;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
public class CourseRosterService {
    private final CourseRepository courses;
    private final UserRepository users;

    CourseRosterService(CourseRepository courses, UserRepository users) {
        this.courses = courses;
        this.users = users;
    }

    public List<Member> list(long instructorId, long courseId) {
        requireInstructor(instructorId, courseId);
        return courses.roster(courseId);
    }

    @Transactional
    public ImportResult importRoster(long instructorId, long courseId, MultipartFile file) {
        requireInstructor(instructorId, courseId);
        CourseRepository.Course course = courses.lockById(courseId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Course not found."));
        if (course.archived()) {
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

        // Keep identity matching stable until all validated users and memberships have been saved.
        courses.lockUserWrites();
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
            User saved = user.getId() == null ? users.saveAndFlush(user) : user;
            if (courses.addMembership(saved.getId(), courseId, CourseRole.STUDENT)) {
                enrolled++;
            }
        }
        return new ImportResult(enrolled, csv.rows().size() - enrolled, List.of());
    }

    private void requireInstructor(long userId, long courseId) {
        if (!courses.isInstructor(userId, courseId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only course instructors can access this roster.");
        }
    }

    public record Member(long id, String name, String email, String studentId, CourseRole role) {
    }

    public record ImportResult(int enrolled, int skipped, List<String> invalidRecords) {
    }
}
