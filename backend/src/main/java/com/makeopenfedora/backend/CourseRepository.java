package com.makeopenfedora.backend;

import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
class CourseRepository {
    record Course(long id, String name, String classCode, boolean archived) {
    }

    private static final RowMapper<Course> COURSE = (row, index) -> new Course(
            row.getLong("id"), row.getString("name"), row.getString("class_code"), row.getBoolean("archived"));

    private final JdbcTemplate jdbc;

    CourseRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    List<CourseService.CourseView> findForUser(long userId) {
        return jdbc.query("""
                SELECT c.*, membership.role FROM user_courses membership
                JOIN courses c ON c.id = membership.course_id
                WHERE membership.user_id = ?
                ORDER BY c.name, c.id
                """, (row, index) -> CourseService.CourseView.from(
                COURSE.mapRow(row, index), CourseRole.valueOf(row.getString("role"))), userId);
    }

    Optional<Course> create(String name, String classCode) {
        return jdbc.query("""
                INSERT INTO courses (name, class_code) VALUES (?, ?)
                ON CONFLICT (class_code) DO NOTHING RETURNING *
                """, COURSE, name, classCode).stream().findFirst();
    }

    // Hold the course row until joining finishes so archiving and joining cannot race.
    Optional<Course> lockByCode(String classCode) {
        return jdbc.query("SELECT * FROM courses WHERE class_code = ? FOR UPDATE",
                COURSE, classCode).stream().findFirst();
    }

    boolean addMembership(long userId, long courseId, CourseRole role) {
        return jdbc.update("""
                INSERT INTO user_courses (user_id, course_id, role) VALUES (?, ?, ?)
                ON CONFLICT (user_id, course_id) DO NOTHING
                """, userId, courseId, role.name()) == 1;
    }

    Optional<Course> setArchived(long userId, long courseId, boolean archived) {
        return jdbc.query("""
                UPDATE courses c SET archived = ? WHERE c.id = ? AND EXISTS (
                    SELECT 1 FROM user_courses membership WHERE membership.course_id = c.id
                    AND membership.user_id = ? AND membership.role = ?
                ) RETURNING c.*
                """, COURSE, archived, courseId, userId, CourseRole.INSTRUCTOR.name()).stream().findFirst();
    }

    Optional<Course> lockById(long courseId) {
        return jdbc.query("SELECT * FROM courses WHERE id = ? FOR UPDATE", COURSE, courseId).stream().findFirst();
    }

    boolean isInstructor(long userId, long courseId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM user_courses WHERE user_id = ? AND course_id = ? AND role = ?)
                """, Boolean.class, userId, courseId, CourseRole.INSTRUCTOR.name()));
    }

    List<CourseRosterService.Member> roster(long courseId) {
        return jdbc.query("""
                SELECT u.id, u.name, u.email, u.student_id, membership.role
                FROM user_courses membership JOIN users u ON u.id = membership.user_id
                WHERE membership.course_id = ?
                ORDER BY u.name, u.id
                """, (row, index) -> new CourseRosterService.Member(row.getLong("id"), row.getString("name"),
                row.getString("email"), row.getString("student_id"), CourseRole.valueOf(row.getString("role"))), courseId);
    }

    void lockUserWrites() {
        jdbc.execute("LOCK TABLE users IN SHARE ROW EXCLUSIVE MODE");
    }
}
