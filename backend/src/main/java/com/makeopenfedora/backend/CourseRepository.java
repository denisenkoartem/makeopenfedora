package com.makeopenfedora.backend;

import java.util.Optional;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

interface CourseRepository extends JpaRepository<Course, Long> {
    // Joining, roster imports, and archive changes serialize on the same course row.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Course> findByClassCode(String classCode);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Course> findForUpdateById(long id);

    boolean existsByClassCode(String classCode);
}
