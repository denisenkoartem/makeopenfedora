package com.makeopenfedora.backend;

import java.util.List;
import java.util.Locale;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class CourseService {
    private final CourseRepository courses;

    CourseService(CourseRepository courses) {
        this.courses = courses;
    }

    public List<CourseView> list(long userId) {
        return courses.findForUser(userId);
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
        CourseRepository.Course course = courses.create(courseName, normalizeCode(code))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "This class code is already in use."));
        courses.addMembership(userId, course.id(), CourseRole.INSTRUCTOR);
        return CourseView.from(course, CourseRole.INSTRUCTOR);
    }

    @Transactional
    public CourseView join(long userId, String code) {
        CourseRepository.Course course = courses.lockByCode(normalizeCode(code))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Class code was not found."));
        if (course.archived()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This course is archived.");
        }
        if (!courses.addMembership(userId, course.id(), CourseRole.STUDENT)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "You already belong to this course.");
        }
        return CourseView.from(course, CourseRole.STUDENT);
    }

    @Transactional
    public CourseView setArchived(long userId, long courseId, boolean archived) {
        CourseRepository.Course course = courses.setArchived(userId, courseId, archived)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.FORBIDDEN, "Only this course's instructors can change its archive status."));
        return CourseView.from(course, CourseRole.INSTRUCTOR);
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
        static CourseView from(CourseRepository.Course course, CourseRole role) {
            return new CourseView(course.id(), course.name(), course.classCode(), course.archived(), role);
        }
    }
}
