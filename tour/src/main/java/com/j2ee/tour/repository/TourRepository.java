package com.j2ee.tour.repository;

import com.j2ee.tour.model.Tour;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface TourRepository extends JpaRepository<Tour, Long>, TourSearchRepository {

    @Override
    @EntityGraph(attributePaths = {"accommodation", "tourGuide"})
    Page<Tour> findAll(Pageable pageable);

    Page<Tour> findByTourStatus(String tourStatus, org.springframework.data.domain.Pageable pageable);

    @EntityGraph(attributePaths = {"accommodation", "tourGuide"})
    @Query("select t from Tour t where (:status is null or t.tourStatus = :status) "
            + "and (:q is null or :q = '' or lower(function('unaccent', t.tourName)) "
            + "like lower(concat('%', function('unaccent', :q), '%')) escape '!')")
    Page<Tour> searchAdmin(@Param("q") String q, @Param("status") String status, Pageable pageable);

    Optional<Tour> findByTourIdAndTourStatus(Long tourId, String tourStatus);

    boolean existsByTourIdAndTourStatus(Long tourId, String tourStatus);

    @Query("select count(t), coalesce(sum(case when t.tourStatus = :status then 1 else 0 end), 0) from Tour t")
    Object[] aggregateTourCounts(@Param("status") String status);
}
