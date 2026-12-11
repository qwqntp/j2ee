package com.j2ee.tour.service;

import com.j2ee.tour.repository.AdminCustomerRepository;
import com.j2ee.tour.repository.AdminPaymentRepository;
import com.j2ee.tour.repository.CustomerRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AdminSearchEscapingTest {

    @Test
    void customerPercentIsLiteral() {
        var repository = mock(AdminCustomerRepository.class);
        when(repository.search(any(), any())).thenReturn(Page.empty());
        var service = new AdminCustomerQueryService(repository, mock(CustomerRepository.class));
        service.list(PageRequest.of(0, 10), "%");
        ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
        verify(repository).search(captor.capture(), any());
        assertEquals("\\%", captor.getValue());
    }

    @Test
    void customerUnderscoreIsPreservedAndEscaped() {
        var repository = mock(AdminCustomerRepository.class);
        when(repository.search(any(), any())).thenReturn(Page.empty());
        var service = new AdminCustomerQueryService(repository, mock(CustomerRepository.class));
        service.list(PageRequest.of(0, 10), "  a_b  ");
        ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
        verify(repository).search(captor.capture(), any());
        assertEquals("a\\_b", captor.getValue());
    }

    @Test
    void customerBackslashPercentUnderscoreEscapedInOrder() {
        var repository = mock(AdminCustomerRepository.class);
        when(repository.search(any(), any())).thenReturn(Page.empty());
        var service = new AdminCustomerQueryService(repository, mock(CustomerRepository.class));
        service.list(PageRequest.of(0, 10), "a\\b%c_d");
        ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
        verify(repository).search(captor.capture(), any());
        assertEquals("a\\\\b\\%c\\_d", captor.getValue());
    }

    @Test
    void paymentPercentIsLiteral() {
        var repository = mock(AdminPaymentRepository.class);
        when(repository.search(any(), any(), any(), any(), any(), any())).thenReturn(Page.empty());
        var service = new AdminPaymentQueryService(repository);
        service.list(PageRequest.of(0, 10), null, null, null, null, "%");
        ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
        verify(repository).search(any(), any(), any(), any(), captor.capture(), any());
        assertEquals("\\%", captor.getValue());
    }

    @Test
    void paymentUnderscoreIsPreservedAndEscaped() {
        var repository = mock(AdminPaymentRepository.class);
        when(repository.search(any(), any(), any(), any(), any(), any())).thenReturn(Page.empty());
        var service = new AdminPaymentQueryService(repository);
        service.list(PageRequest.of(0, 10), null, null, null, null, "TXN_1");
        ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
        verify(repository).search(any(), any(), any(), any(), captor.capture(), any());
        assertEquals("TXN\\_1", captor.getValue());
    }
}
