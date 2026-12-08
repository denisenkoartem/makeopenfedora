package com.makeopenfedora.backend;

import java.security.Principal;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/courses")
public class CourseController {
    private final CourseService courses;
    private final UserRepository users;

    CourseController(CourseService courses, UserRepository users) {
        this.courses = courses;
        this.users = users;
    }

    @GetMapping
    public CourseList list(HttpServletRequest request) {
        long userId = currentUserId(request);
        return new CourseList(request.isUserInRole("COURSE_CREATOR"), courses.list(userId));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CourseService.CourseView create(HttpServletRequest request, @RequestBody CreateCourse input) {
        return courses.create(currentUserId(request), request.isUserInRole("COURSE_CREATOR"),
                input.name(), input.classCode());
    }

    @PostMapping("/join")
    @ResponseStatus(HttpStatus.CREATED)
    public CourseService.CourseView join(HttpServletRequest request, @RequestBody JoinCourse input) {
        return courses.join(currentUserId(request), input.classCode());
    }

    @PatchMapping("/{id}/archive")
    public CourseService.CourseView archive(HttpServletRequest request, @PathVariable long id) {
        return courses.setArchived(currentUserId(request), id, true);
    }

    @PatchMapping("/{id}/restore")
    public CourseService.CourseView restore(HttpServletRequest request, @PathVariable long id) {
        return courses.setArchived(currentUserId(request), id, false);
    }

    @GetMapping("/{id}/roster")
    public List<CourseService.Member> roster(HttpServletRequest request, @PathVariable long id) {
        return courses.roster(currentUserId(request), id);
    }

    @PostMapping(path = "/{id}/roster/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<CourseService.ImportResult> importRoster(HttpServletRequest request,
            @PathVariable long id, @RequestParam("file") MultipartFile file) {
        CourseService.ImportResult result = courses.importRoster(currentUserId(request), id, file);
        return ResponseEntity.status(result.invalidRecords().isEmpty() ? HttpStatus.OK : HttpStatus.BAD_REQUEST)
                .body(result);
    }

    private long currentUserId(HttpServletRequest request) {
        Principal principal = request.getUserPrincipal();
        if (principal == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sign in to manage courses.");
        }

        // The future authentication adapter maps a verified external identity to a local user ID.
        long id;
        try {
            id = Long.parseLong(principal.getName());
        } catch (NumberFormatException exception) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Your account is not linked to a local user.");
        }
        if (!users.existsById(id)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Your account is not linked to a local user.");
        }
        return id;
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ProblemDetail> requestError(ResponseStatusException exception) {
        return ResponseEntity.status(exception.getStatusCode()).body(exception.getBody());
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ProblemDetail> conflictingWrite() {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.CONFLICT, "A class code or user identity conflicts with existing data. Check the input and try again.");
        return ResponseEntity.status(HttpStatus.CONFLICT).body(problem);
    }

    public record CourseList(boolean canCreate, List<CourseService.CourseView> courses) {
    }

    public record CreateCourse(String name, String classCode) {
    }

    public record JoinCourse(String classCode) {
    }
}
