package com.makeopenfedora.backend;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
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

    private static final String STUDENT_ID_HEADER = "student_id";
    private static final Set<String> REQUIRED_HEADERS = Set.of("name", "email");
    private static final Set<String> ALLOWED_HEADERS = Set.of("name", "email", STUDENT_ID_HEADER);
    private static final Pattern EMAIL = Pattern.compile("[^\\s@]+@[^\\s@]+");
    private static final CSVFormat ROSTER_FORMAT = CSVFormat.RFC4180.builder()
            .setHeader()
            .setSkipHeaderRecord(true)
            .setIgnoreHeaderCase(true)
            .setIgnoreEmptyLines(true)
            .setTrim(true)
            .get();

    private final StudentRepository students;

    public StudentController(StudentRepository students) {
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
        Student student = toStudent(input, "");
        return StudentResponse.from(students.saveAndFlush(student));
    }

    @PostMapping(path = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public ImportResponse importRoster(@RequestParam("file") MultipartFile file) {
        List<Student> roster = readRoster(file);
        students.saveAllAndFlush(roster);
        return new ImportResponse(roster.size());
    }

    private List<Student> readRoster(MultipartFile file) {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(file.getInputStream(), StandardCharsets.UTF_8.newDecoder()))) {
            reader.mark(1);
            if (reader.read() != '\uFEFF') {
                reader.reset();
            }

            try (CSVParser parser = ROSTER_FORMAT.parse(reader)) {
                List<String> headers = parser.getHeaderNames().stream()
                        .map(header -> header.toLowerCase(Locale.ROOT))
                        .toList();
                if (!headers.containsAll(REQUIRED_HEADERS) || !ALLOWED_HEADERS.containsAll(headers)
                        || headers.stream().distinct().count() != headers.size()) {
                    throw badRequest("CSV must have name and email headers, an optional student_id header, "
                            + "and no other headers, each at most once");
                }
                boolean hasStudentId = headers.contains(STUDENT_ID_HEADER);

                List<Student> roster = new ArrayList<>();
                for (CSVRecord row : parser.getRecords()) {
                    String context = "CSV record " + row.getRecordNumber() + ": ";
                    if (!row.isConsistent()) {
                        throw badRequest(context + "expected " + headers.size() + " fields");
                    }
                    String studentId = hasStudentId ? row.get(STUDENT_ID_HEADER) : null;
                    StudentInput input = new StudentInput(row.get("name"), row.get("email"), studentId);
                    roster.add(toStudent(input, context));
                }
                if (roster.isEmpty()) {
                    throw badRequest("CSV must contain at least one student");
                }
                return roster;
            }
        } catch (IOException | UncheckedIOException | IllegalArgumentException exception) {
            throw badRequest("Upload a valid UTF-8 CSV file with name and email headers and an optional student_id header");
        }
    }

    private Student toStudent(StudentInput input, String context) {
        String name = input.name() == null ? "" : input.name().strip();
        String email = input.email() == null ? "" : input.email().strip().toLowerCase(Locale.ROOT);
        String studentId = input.studentId() == null || input.studentId().isBlank()
                ? null
                : input.studentId().strip();

        if (name.isEmpty() || name.length() > 255 || name.indexOf(0) >= 0) {
            throw badRequest(context + "name must contain between 1 and 255 valid characters");
        }
        if (email.length() > 255 || email.indexOf(0) >= 0 || !EMAIL.matcher(email).matches()) {
            throw badRequest(context + "email must be valid and at most 255 characters");
        }
        if (studentId != null && (studentId.length() > 255 || studentId.indexOf(0) >= 0)) {
            throw badRequest(context + "student ID must be at most 255 valid characters");
        }
        return new Student(name, email, studentId);
    }

    private ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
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
        private static StudentResponse from(Student student) {
            return new StudentResponse(student.getId(), student.getName(), student.getEmail(), student.getStudentId());
        }
    }

    public record ImportResponse(int imported) {
    }
}
