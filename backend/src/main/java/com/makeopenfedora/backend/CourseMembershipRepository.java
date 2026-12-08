package com.makeopenfedora.backend;

import java.util.List;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

interface CourseMembershipRepository extends JpaRepository<CourseMembership, CourseMembership.Key> {
    @EntityGraph(attributePaths = "course")
    List<CourseMembership> findByUserIdOrderByCourseNameAscCourseIdAsc(long userId);

    @EntityGraph(attributePaths = "user")
    List<CourseMembership> findByCourseIdOrderByUserNameAscUserIdAsc(long courseId);

    boolean existsByUserIdAndCourseIdAndRole(long userId, long courseId, CourseRole role);
}
