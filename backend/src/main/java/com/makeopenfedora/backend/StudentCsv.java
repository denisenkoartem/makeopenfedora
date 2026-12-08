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
import org.springframework.http.HttpStatus;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

final class StudentCsv {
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

    private StudentCsv() {
    }

    static ParsedRoster read(MultipartFile file) {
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
                List<Row> rows = new ArrayList<>();
                List<String> errors = new ArrayList<>();
                for (CSVRecord record : parser) {
                    String context = "CSV record " + record.getRecordNumber() + ": ";
                    try {
                        if (!record.isConsistent()) {
                            throw badRequest(context + "expected " + headers.size() + " fields");
                        }
                        User user = toUser(record.get("name"), record.get("email"),
                                hasStudentId ? record.get(STUDENT_ID_HEADER) : null, context);
                        rows.add(new Row(context, user));
                    } catch (ResponseStatusException exception) {
                        errors.add(exception.getReason());
                    }
                }
                if (rows.isEmpty() && errors.isEmpty()) {
                    throw badRequest("CSV must contain at least one student");
                }
                return new ParsedRoster(rows, errors);
            }
        } catch (IOException | UncheckedIOException | IllegalArgumentException exception) {
            throw badRequest("Upload a valid UTF-8 CSV file with name and email headers and an optional student_id header");
        }
    }

    static User toUser(String rawName, String rawEmail, String rawStudentId, String context) {
        String name = rawName == null ? "" : rawName.strip();
        String email = rawEmail == null ? "" : rawEmail.strip().toLowerCase(Locale.ROOT);
        String studentId = rawStudentId == null || rawStudentId.isBlank() ? null : rawStudentId.strip();

        if (name.isEmpty() || name.length() > 255 || name.indexOf(0) >= 0) {
            throw badRequest(context + "name must contain between 1 and 255 valid characters");
        }
        if (email.length() > 255 || email.indexOf(0) >= 0 || !EMAIL.matcher(email).matches()) {
            throw badRequest(context + "email must be valid and at most 255 characters");
        }
        if (studentId != null && (studentId.length() > 255 || studentId.indexOf(0) >= 0)) {
            throw badRequest(context + "student ID must be at most 255 valid characters");
        }
        return new User(name, email, studentId);
    }

    static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    record Row(String context, User user) {
    }

    record ParsedRoster(List<Row> rows, List<String> errors) {
    }
}
