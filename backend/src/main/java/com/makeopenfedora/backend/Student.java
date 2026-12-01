package com.makeopenfedora.backend;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "students")
public class Student {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false, unique = true)
    private String email;

    @Column(length = 8, unique = true)
    private String ubid;

    protected Student() {
    }

    public Student(String name, String email, String ubid) {
        if (ubid == null || !ubid.matches("[0-9]{8}")) {
            throw new IllegalArgumentException("UBID must contain exactly eight digits");
        }
        this.name = name;
        this.email = email;
        this.ubid = ubid;
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getUbid() {
        return ubid;
    }

    public String getEmail() {
        return email;
    }
}
