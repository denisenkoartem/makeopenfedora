package com.makeopenfedora.backend;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "courses")
class Course {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    @Column(name = "class_code", length = 50, nullable = false, unique = true)
    private String classCode;

    @Column(nullable = false)
    private boolean archived;

    protected Course() {
    }

    Course(String name, String classCode) {
        this.name = name;
        this.classCode = classCode;
    }

    Long getId() {
        return id;
    }

    String getName() {
        return name;
    }

    String getClassCode() {
        return classCode;
    }

    boolean isArchived() {
        return archived;
    }

    void setArchived(boolean archived) {
        this.archived = archived;
    }
}
