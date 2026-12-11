package com.j2ee.tour.repository;

import com.j2ee.tour.model.TouristDestination;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface TouristDestinationRepository extends JpaRepository<TouristDestination, Long> {
    List<TouristDestination> findAllByOrderByDestinationNameAsc();

    Page<TouristDestination> findByDestinationNameContainingIgnoreCaseOrLocationContainingIgnoreCase(
            String name, String location, Pageable pageable);

}
