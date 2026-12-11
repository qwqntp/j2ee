package com.j2ee.tour.service;

import com.j2ee.tour.common.PageResponse;
import com.j2ee.tour.dto.request.TouristDestinationRequest;
import com.j2ee.tour.dto.response.TouristDestinationResponse;
import com.j2ee.tour.model.TouristDestination;
import com.j2ee.tour.repository.TouristDestinationRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Pageable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.NoSuchElementException;

@Service
public class TouristDestinationService {
    private final TouristDestinationRepository destinationRepository;
    private final TourCacheInvalidator cacheInvalidator;

    // Optional setter keeps legacy constructors and their unit tests intact.
    private AuditLogService auditLogService;

    @Autowired(required = false)
    public void setAuditLogService(AuditLogService auditLogService) {
        this.auditLogService = auditLogService;
    }

    private void audit(String action, Long id, String details) {
        if (auditLogService != null) {
            auditLogService.record("DESTINATION", id, action, null, details);
        }
    }

    public TouristDestinationService(TouristDestinationRepository destinationRepository,
                                     TourCacheInvalidator cacheInvalidator) {
        this.destinationRepository = destinationRepository;
        this.cacheInvalidator = cacheInvalidator;
    }

    @Transactional(readOnly = true)
    public PageResponse<TouristDestinationResponse> list(Pageable pageable) {
        return list(pageable, null);
    }

    @Transactional(readOnly = true)
    public PageResponse<TouristDestinationResponse> list(Pageable pageable, String search) {
        if (search == null || search.isBlank()) {
            return PageResponse.from(destinationRepository.findAll(pageable), TouristDestinationResponse::from);
        }
        String term = search.trim();
        return PageResponse.from(
                destinationRepository.findByDestinationNameContainingIgnoreCaseOrLocationContainingIgnoreCase(
                        term, term, pageable),
                TouristDestinationResponse::from);
    }

    @Transactional(readOnly = true)
    public TouristDestinationResponse get(Long id) {
        return TouristDestinationResponse.from(find(id));
    }

    @Transactional
    public TouristDestinationResponse create(TouristDestinationRequest request) {
        TouristDestination destination = new TouristDestination();
        apply(destination, request);
        TouristDestination saved = destinationRepository.save(destination);
        audit("DESTINATION_CREATED", saved.getDestinationId(), saved.getDestinationName());
        TouristDestinationResponse response = TouristDestinationResponse.from(saved);
        cacheInvalidator.invalidateAfterCommit();
        return response;
    }

    @Transactional
    public TouristDestinationResponse update(Long id, TouristDestinationRequest request) {
        TouristDestination destination = find(id);
        apply(destination, request);
        TouristDestination saved = destinationRepository.save(destination);
        audit("DESTINATION_UPDATED", saved.getDestinationId(), saved.getDestinationName());
        TouristDestinationResponse response = TouristDestinationResponse.from(saved);
        cacheInvalidator.invalidateAfterCommit();
        return response;
    }

    @Transactional
    public void delete(Long id) {
        TouristDestination destination = find(id);
        String name = destination.getDestinationName();
        destinationRepository.delete(destination);
        audit("DESTINATION_DELETED", id, name);
        cacheInvalidator.invalidateAfterCommit();
    }

    private void apply(TouristDestination destination, TouristDestinationRequest request) {
        destination.setDestinationName(request.name());
        destination.setLocation(request.location());
        destination.setDescription(request.description());
        destination.setEntryFee(request.entryFee());
    }

    private TouristDestination find(Long id) {
        return destinationRepository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Tourist destination not found"));
    }
}
