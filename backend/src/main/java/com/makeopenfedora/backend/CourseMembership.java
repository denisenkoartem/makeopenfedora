package com.makeopenfedora.backend;

import java.io.Serializable;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "user_courses")
@IdClass(CourseMembership.Key.class)
class CourseMembership {
    record Key(Long user, Long course) implements Serializable {
    }

    @Id
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id")
    private User user;

    @Id
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "course_id")
    private Course course;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private CourseRole role;

    protected CourseMembership() {
    }

    CourseMembership(User user, Course course, CourseRole role) {
        this.user = user;
        this.course = course;
        this.role = role;
    }

    User getUser() {
        return user;
    }

    Course getCourse() {
        return course;
    }

    CourseRole getRole() {
        return role;
    }
}
