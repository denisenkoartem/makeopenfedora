package com.makeopenfedora.backend;

import java.util.List;

import org.springframework.data.domain.Sort;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/students")
public class StudentController {

    private final StudentRepository students;

    public StudentController(StudentRepository students) {
        this.students = students;
    }

    @GetMapping
    public List<StudentResponse> listStudents() {
        return students.findAll(Sort.by("name", "id")).stream()
                .map(student -> new StudentResponse(student.getId(), student.getName(), student.getEmail(), student.getUbid()))
                .toList();
    }

    public record StudentResponse(Long id, String name, String email, String ubid) {
    }
}
