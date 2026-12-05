package com.j2ee.tour.messaging;

import com.j2ee.tour.model.Account;
import com.j2ee.tour.model.Booking;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.LocalDateTime;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class OutboxTransactionBoundaryTest {
    @Test
    void inAppIntentRollsBackWithBusinessTransaction() throws Exception {
        DataSource source = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        PreparedStatement statement = mock(PreparedStatement.class);
        when(source.getConnection()).thenReturn(connection);
        when(connection.getAutoCommit()).thenReturn(true);
        when(connection.prepareStatement(anyString())).thenReturn(statement);
        when(statement.executeUpdate()).thenReturn(1);
        var manager = new DataSourceTransactionManager(source);
        var factory = new ProxyFactory(new InAppEventOutbox(new JdbcTemplate(source)));
        factory.addAdvice(new TransactionInterceptor(manager, new AnnotationTransactionAttributeSource()));
        var outbox = (InAppEventOutbox) factory.getProxy();
        var booking = new Booking();
        booking.setBookingId(10L);
        var account = new Account();
        account.setAccountId(7L);
        booking.setAccount(account);
        assertThatThrownBy(() -> new TransactionTemplate(manager).executeWithoutResult(status -> {
            outbox.enqueueBooking(booking, "BOOKING_CONFIRMED", "BOOKING_CONFIRMED:10");
            throw new IllegalStateException("business failure");
        })).isInstanceOf(IllegalStateException.class);
        verify(statement).executeUpdate();
        verify(connection).rollback();
        verify(connection, never()).commit();
        verify(source, times(1)).getConnection();
    }

    @Test
    void verifiedPaymentFailureIntentJoinsBusinessTransaction() throws Exception {
        DataSource source = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        PreparedStatement statement = mock(PreparedStatement.class);
        when(source.getConnection()).thenReturn(connection);
        when(connection.getAutoCommit()).thenReturn(true);
        when(connection.prepareStatement(anyString())).thenReturn(statement);
        when(statement.executeUpdate()).thenReturn(1);
        var manager = new DataSourceTransactionManager(source);
        var factory = new ProxyFactory(new InAppEventOutbox(new JdbcTemplate(source)));
        factory.addAdvice(new TransactionInterceptor(manager, new AnnotationTransactionAttributeSource()));
        var outbox = (InAppEventOutbox) factory.getProxy();
        var booking = new Booking();
        booking.setBookingId(10L);
        var account = new Account();
        account.setAccountId(7L);
        booking.setAccount(account);
        assertThatThrownBy(() -> new TransactionTemplate(manager).executeWithoutResult(status -> {
            outbox.enqueueBooking(booking, "PAYMENT_FAILED", "PAYMENT_FAILED:22");
            throw new IllegalStateException("payment transaction failed");
        })).isInstanceOf(IllegalStateException.class);
        verify(statement).executeUpdate();
        verify(connection).rollback();
        verify(connection, never()).commit();
        verify(source, times(1)).getConnection();
    }
    @Test
    void securityIntentsJoinTheBusinessTransactionAndRollbackWithIt() throws Exception {
        DataSource source = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        PreparedStatement statement = mock(PreparedStatement.class);
        when(source.getConnection()).thenReturn(connection);
        when(connection.getAutoCommit()).thenReturn(true);
        when(connection.prepareStatement(anyString())).thenReturn(statement);
        when(statement.executeUpdate()).thenReturn(1);
        var manager = new DataSourceTransactionManager(source);
        var cipher = new SecurityTokenCipher(java.util.Base64.getEncoder().encodeToString(new byte[32]));
        var factory = new ProxyFactory(new SecurityEmailOutbox(new JdbcTemplate(source), cipher));
        factory.addAdvice(new TransactionInterceptor(manager, new AnnotationTransactionAttributeSource()));
        var outbox = (SecurityEmailOutbox) factory.getProxy();
        assertThatThrownBy(() -> new TransactionTemplate(manager).executeWithoutResult(status -> {
            outbox.enqueue(10L, "guest@example.invalid", "PASSWORD_RESET", "synthetic-token");
            outbox.enqueuePasswordChanged(10L, "guest@example.invalid");
            throw new IllegalStateException("business failure");
        })).isInstanceOf(IllegalStateException.class);
        verify(statement, times(3)).executeUpdate();
        verify(connection).rollback();
        verify(connection, never()).commit();
        verify(source, times(1)).getConnection();
    }
    @Test
    void enqueueWithoutBusinessTransactionFailsBeforeObtainingConnection() {
        DataSource source = mock(DataSource.class);
        var manager = new DataSourceTransactionManager(source);
        var factory = new ProxyFactory(new BusinessEmailOutbox(new JdbcTemplate(source), mock(InAppEventOutbox.class)));
        factory.addAdvice(new TransactionInterceptor(manager, new AnnotationTransactionAttributeSource()));
        var outbox = (BusinessEmailOutbox) factory.getProxy();
        assertThatThrownBy(() -> outbox.enqueue(new Booking(), "BOOKING_CREATED"))
                .isInstanceOf(org.springframework.transaction.IllegalTransactionStateException.class);
        verifyNoInteractions(source);
    }

    @Test
    void outboxJoinsBusinessConnectionAndFailureRollsBackThatConnection() throws Exception {
        DataSource source = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        PreparedStatement statement = mock(PreparedStatement.class);
        when(source.getConnection()).thenReturn(connection);
        when(connection.getAutoCommit()).thenReturn(true);
        when(connection.prepareStatement(anyString())).thenReturn(statement);
        when(statement.executeUpdate()).thenReturn(1);
        var manager = new DataSourceTransactionManager(source);
        var proxyFactory = new ProxyFactory(new BusinessEmailOutbox(new JdbcTemplate(source), mock(InAppEventOutbox.class)));
        proxyFactory.addAdvice(new TransactionInterceptor(manager, new AnnotationTransactionAttributeSource()));
        var outbox = (BusinessEmailOutbox) proxyFactory.getProxy();
        var booking = new Booking();
        booking.setBookingId(10L);
        booking.setBookingCode("BK-10");
        booking.setBookingTotalAmount(BigDecimal.TEN);
        var account = new Account();
        account.setAccountEmail("guest@example.invalid");
        booking.setAccount(account);

        assertThatThrownBy(() -> new TransactionTemplate(manager).executeWithoutResult(status -> {
            outbox.enqueue(booking, "BOOKING_CREATED");
            throw new IllegalStateException("business failure");
        })).isInstanceOf(IllegalStateException.class);
        verify(connection).prepareStatement(org.mockito.ArgumentMatchers.contains("INSERT INTO business_email_outbox"));
        verify(statement).executeUpdate();
        verify(connection).rollback();
        verify(connection, never()).commit();
        verify(source, times(1)).getConnection();
    }

    @Test
    void departureReminderWritesBothChannelsInsideOneRollbackBoundary() throws Exception {
        DataSource source = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        PreparedStatement statement = mock(PreparedStatement.class);
        when(source.getConnection()).thenReturn(connection);
        when(connection.getAutoCommit()).thenReturn(true);
        when(connection.prepareStatement(anyString())).thenReturn(statement);
        when(statement.executeUpdate()).thenReturn(1);
        var manager = new DataSourceTransactionManager(source);
        var inAppFactory = new ProxyFactory(new InAppEventOutbox(new JdbcTemplate(source)));
        inAppFactory.addAdvice(new TransactionInterceptor(manager, new AnnotationTransactionAttributeSource()));
        var inApp = (InAppEventOutbox) inAppFactory.getProxy();
        var emailFactory = new ProxyFactory(new BusinessEmailOutbox(new JdbcTemplate(source), inApp));
        emailFactory.addAdvice(new TransactionInterceptor(manager, new AnnotationTransactionAttributeSource()));
        var outbox = (BusinessEmailOutbox) emailFactory.getProxy();
        var booking = new Booking();
        booking.setBookingId(42L);
        booking.setBookingCode("BK-42");
        booking.setBookingTotalAmount(BigDecimal.TEN);
        var account = new Account();
        account.setAccountId(7L);
        account.setAccountEmail("guest@example.invalid");
        booking.setAccount(account);

        assertThatThrownBy(() -> outbox.enqueueDepartureReminder(booking,
                LocalDateTime.of(2026, 12, 6, 9, 0)))
                .isInstanceOf(org.springframework.transaction.IllegalTransactionStateException.class);
        assertThatThrownBy(() -> new TransactionTemplate(manager).executeWithoutResult(status -> {
            outbox.enqueueDepartureReminder(booking, LocalDateTime.of(2026, 12, 6, 9, 0));
            throw new IllegalStateException("business failure");
        })).isInstanceOf(IllegalStateException.class);
        verify(statement, times(2)).executeUpdate();
        verify(connection).rollback();
        verify(connection, never()).commit();
        verify(source, times(1)).getConnection();
    }
}
