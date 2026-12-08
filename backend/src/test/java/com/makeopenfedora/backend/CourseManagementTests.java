package com.makeopenfedora.backend;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@EnabledIfEnvironmentVariable(named = "RUN_COURSE_INTEGRATION_TESTS", matches = "true")
class CourseManagementTests {
    @Autowired
    private WebApplicationContext web;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private UserRepository users;
    @Autowired
    private CourseService courses;

    private MockMvc api;
    private String token;

    @BeforeEach
    void setUp() {
        api = MockMvcBuilders.webAppContextSetup(web).build();
        token = UUID.randomUUID().toString();
    }

    @Test
    void legacyStudentSurvivesAndStudentEndpointsStillCreateAndImport() throws Exception {
        api.perform(get("/api/students"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == 41)].studentId").value("00123456"))
                .andExpect(jsonPath("$[?(@.id == 41)].email").value("legacy@example.test"));

        String manualEmail = "manual-" + token + "@example.test";
        api.perform(post("/api/students").contentType("application/json")
                        .content("{\"name\":\"Manual\",\"email\":\"" + manualEmail + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value(manualEmail));

        String csvEmail = "csv-" + token + "@example.test";
        MockMultipartFile csv = new MockMultipartFile("file", "roster.csv", "text/csv",
                ("name,email,student_id\nImported," + csvEmail + ",CSV-" + token + "\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));
        api.perform(multipart("/api/students/import").file(csv))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.imported").value(1));
        assertThat(jdbc.queryForObject("SELECT student_id FROM users WHERE email = ?", String.class, csvEmail))
                .isEqualTo("CSV-" + token);
    }

    @Test
    void membershipRolesAndArchivesAreEnforcedThroughTheApi() throws Exception {
        long instructor = user("instructor");
        long firstStudent = user("first");
        long secondStudent = user("second");
        long otherInstructor = user("other-instructor");
        String path = "/api/courses";
        String code = token;
        String courseBody = "{\"name\":\"First course\",\"classCode\":\"" + code + "\"}";
        String joinBody = "{\"classCode\":\"" + code + "\",\"role\":\"INSTRUCTOR\",\"userId\":" + instructor + "}";

        api.perform(get(path).header("X-User-Id", instructor).header("X-Role", "COURSE_CREATOR"))
                .andExpect(status().isUnauthorized());
        api.perform(post(path).with(identity(firstStudent, false)).contentType("application/json").content(courseBody))
                .andExpect(status().isForbidden());
        api.perform(post(path).with(identity(instructor, true)).contentType("application/json").content(courseBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("INSTRUCTOR"));
        api.perform(post(path).with(identity(otherInstructor, true)).contentType("application/json").content(courseBody))
                .andExpect(status().isConflict());

        long courseId = jdbc.queryForObject("SELECT id FROM courses WHERE class_code = ?", Long.class,
                code.toUpperCase(java.util.Locale.ROOT));
        assertThat(role(instructor, courseId)).isEqualTo("INSTRUCTOR");

        api.perform(post(path + "/join").with(identity(firstStudent, false)).contentType("application/json").content(joinBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(courseId))
                .andExpect(jsonPath("$.role").value("STUDENT"));
        api.perform(post(path + "/join").with(identity(firstStudent, false)).contentType("application/json").content(joinBody))
                .andExpect(status().isConflict());
        api.perform(post(path + "/join").with(identity(secondStudent, false)).contentType("application/json")
                        .content("{\"classCode\":\"UNKNOWN-" + token + "\"}"))
                .andExpect(status().isNotFound());
        api.perform(post(path + "/join").with(identity(secondStudent, false)).contentType("application/json")
                        .content("{\"classCode\":\"invalid space\"}"))
                .andExpect(status().isBadRequest());
        api.perform(post(path + "/join").with(identity(secondStudent, false)).contentType("application/json").content(joinBody))
                .andExpect(status().isCreated());
        assertThat(role(firstStudent, courseId)).isEqualTo("STUDENT");
        assertThat(role(secondStudent, courseId)).isEqualTo("STUDENT");

        api.perform(post(path).with(identity(firstStudent, true)).contentType("application/json")
                        .content("{\"name\":\"Second course\",\"classCode\":\"SECOND-" + token + "\"}"))
                .andExpect(status().isCreated());
        api.perform(get(path).with(identity(firstStudent, true)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.canCreate").value(true))
                .andExpect(jsonPath("$.courses[0].role").value("STUDENT"))
                .andExpect(jsonPath("$.courses[1].role").value("INSTRUCTOR"));

        String coursePath = path + "/" + courseId;
        api.perform(patch(coursePath + "/archive").with(identity(firstStudent, true)))
                .andExpect(status().isForbidden());
        api.perform(patch(coursePath + "/archive").with(identity(otherInstructor, true)))
                .andExpect(status().isForbidden());
        api.perform(patch(coursePath + "/archive").with(identity(instructor, true)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.archived").value(true));
        api.perform(get(path).with(identity(secondStudent, false)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.courses[0].archived").value(true));
        api.perform(post(path + "/join").with(identity(otherInstructor, true)).contentType("application/json").content(joinBody))
                .andExpect(status().isConflict());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM user_courses WHERE course_id = ?", Long.class, courseId))
                .isEqualTo(3L);

        api.perform(patch(coursePath + "/restore").with(identity(otherInstructor, true)))
                .andExpect(status().isForbidden());
        api.perform(patch(coursePath + "/restore").with(identity(instructor, true)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.archived").value(false));
        api.perform(post(path + "/join").with(identity(otherInstructor, true)).contentType("application/json").content(joinBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("STUDENT"));
    }

    @Test
    void failureToInsertInstructorMembershipRollsBackCourseCreation() {
        assertThatThrownBy(() -> courses.create(-1, true, "Rollback test", token))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM courses WHERE class_code = ?",
                Long.class, token.toUpperCase(java.util.Locale.ROOT))).isZero();
    }

    @Test
    void rosterImportsReuseUsersAndPreserveCourseRoles() throws Exception {
        long instructor = user("roster-instructor");
        long ta = user("roster-ta");
        long existing = user("roster-existing");
        long stranger = user("roster-stranger");
        long course = courses.create(instructor, true, "Roster course", token).id();
        jdbc.update("INSERT INTO user_courses (user_id, course_id, role) VALUES (?, ?, 'TA')", ta, course);
        String path = "/api/courses/" + course + "/roster";
        String instructorEmail = "roster-instructor-" + token + "@example.test";
        String taEmail = "roster-ta-" + token + "@example.test";
        String existingEmail = "roster-existing-" + token + "@example.test";
        String newEmail = "roster-new-" + token + "@example.test";
        String studentId = "ST-" + token;
        String csv = "name,email,student_id\n"
                + "Instructor," + instructorEmail + ",\n"
                + "Assistant," + taEmail + ",\n"
                + "Unchanged name," + existingEmail.toUpperCase(java.util.Locale.ROOT) + ",\n"
                + "\"New, Student\"," + newEmail + "," + studentId + "\n";

        api.perform(get(path)).andExpect(status().isUnauthorized());
        api.perform(get(path).with(identity(stranger, true))).andExpect(status().isForbidden());
        api.perform(multipart(path + "/import").file(csv(csv)).with(identity(ta, false)))
                .andExpect(status().isForbidden());
        api.perform(multipart(path + "/import").file(csv(csv)).with(identity(stranger, true)))
                .andExpect(status().isForbidden());

        api.perform(multipart(path + "/import").file(csv(csv)).with(identity(instructor, false)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enrolled").value(2))
                .andExpect(jsonPath("$.skipped").value(2))
                .andExpect(jsonPath("$.invalidRecords").isEmpty());
        long newUser = users.findByEmail(newEmail).orElseThrow().getId();
        assertThat(role(existing, course)).isEqualTo("STUDENT");
        assertThat(role(newUser, course)).isEqualTo("STUDENT");
        assertThat(role(instructor, course)).isEqualTo("INSTRUCTOR");
        assertThat(role(ta, course)).isEqualTo("TA");
        assertThat(users.findById(existing).orElseThrow().getName()).isEqualTo("roster-existing");

        api.perform(multipart(path + "/import").file(csv(csv)).with(identity(instructor, true)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enrolled").value(0))
                .andExpect(jsonPath("$.skipped").value(4));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM users WHERE email = ?", Long.class, newEmail)).isEqualTo(1L);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM user_courses WHERE course_id = ?", Long.class, course)).isEqualTo(4L);
        api.perform(get(path).with(identity(instructor, false)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.name == 'New, Student')].studentId").value(studentId))
                .andExpect(jsonPath("$[?(@.name == 'roster-ta')].role").value("TA"));
        api.perform(get(path).with(identity(existing, false))).andExpect(status().isForbidden());

        String untouchedEmail = "untouched-" + token + "@example.test";
        String validRow = "Untouched," + untouchedEmail + ",\n";
        String badRows = "name,email,student_id\n" + validRow + "Bad,email missing at,\n,broken,\n";
        api.perform(multipart(path + "/import").file(csv(badRows)).with(identity(instructor, true)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.invalidRecords.length()").value(2));
        api.perform(multipart(path + "/import").file(csv("name,email\n\"unclosed")).with(identity(instructor, true)))
                .andExpect(status().isBadRequest());
        String conflict = "name,email,student_id\n" + validRow + "Conflict,other-" + token + "@example.test," + studentId;
        api.perform(multipart(path + "/import").file(csv(conflict)).with(identity(instructor, true)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.invalidRecords.length()").value(1));
        String inFileConflict = "name,email,student_id\n" + validRow
                + "First,one@example.test,SAME\nSecond,two@example.test,SAME";
        api.perform(multipart(path + "/import").file(csv(inFileConflict)).with(identity(instructor, true)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.invalidRecords.length()").value(1));
        assertThat(users.findByEmail(untouchedEmail)).isEmpty();

        courses.setArchived(instructor, course, true);
        api.perform(multipart(path + "/import").file(csv(csv)).with(identity(instructor, true)))
                .andExpect(status().isConflict());
        api.perform(get(path).with(identity(instructor, true))).andExpect(status().isOk());
    }

    private static MockMultipartFile csv(String text) {
        return new MockMultipartFile("file", "roster.csv", "text/csv",
                text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    private long user(String label) {
        return users.saveAndFlush(new User(label, label + "-" + token + "@example.test", null)).getId();
    }

    private String role(long userId, long courseId) {
        return jdbc.queryForObject("SELECT role FROM user_courses WHERE user_id = ? AND course_id = ?",
                String.class, userId, courseId);
    }

    // MockMvc sets the trusted servlet identity inside the test process.
    private static RequestPostProcessor identity(long userId, boolean canCreate) {
        return request -> {
            request.setUserPrincipal(() -> Long.toString(userId));
            if (canCreate) request.addUserRole("COURSE_CREATOR");
            return request;
        };
    }
}
