package com.makeopenfedora.backend;

import java.util.List;

import org.hibernate.exception.ConstraintViolationException;
import org.hibernate.exception.ConstraintViolationException.ConstraintKind;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/students")
public class StudentController {

    private final UserRepository students;

    public StudentController(UserRepository students) {
        this.students = students;
    }

    @GetMapping
    public List<StudentResponse> listStudents() {
        return students.findAll(Sort.by("name", "id")).stream()
                .map(StudentResponse::from)
                .toList();
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public StudentResponse addStudent(@RequestBody StudentInput input) {
        User student = StudentCsv.toUser(input.name(), input.email(), input.studentId(), "");
        return StudentResponse.from(students.saveAndFlush(student));
    }

    @PostMapping(path = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public ImportResponse importRoster(@RequestParam("file") MultipartFile file) {
        StudentCsv.ParsedRoster parsed = StudentCsv.read(file);
        if (!parsed.errors().isEmpty()) {
            throw StudentCsv.badRequest(parsed.errors().getFirst());
        }
        List<User> roster = parsed.rows().stream().map(StudentCsv.Row::user).toList();
        students.saveAllAndFlush(roster);
        return new ImportResponse(roster.size());
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ProblemDetail> requestError(ResponseStatusException exception) {
        return ResponseEntity.status(exception.getStatusCode()).body(exception.getBody());
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ProblemDetail> duplicateStudent(DataIntegrityViolationException exception) {
        if (exception.getCause() instanceof ConstraintViolationException violation
                && violation.getKind() == ConstraintKind.UNIQUE) {
            ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                    HttpStatus.CONFLICT, "A student email or student ID is duplicated");
            return ResponseEntity.status(HttpStatus.CONFLICT).body(problem);
        }
        throw exception;
    }

    public record StudentInput(String name, String email, String studentId) {
    }

    public record StudentResponse(Long id, String name, String email, String studentId) {
        private static StudentResponse from(User student) {
            return new StudentResponse(student.getId(), student.getName(), student.getEmail(), student.getStudentId());
        }
    }

    public record ImportResponse(int imported) {
    }
}
