package com.parkflow.integration;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.LongStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import com.parkflow.ParkFlowApplication;
import com.parkflow.domain.FloorSummary;
import com.parkflow.domain.ParkingEntryResult;
import com.parkflow.domain.ParkingExitResult;
import com.parkflow.domain.ParkingSessionSnapshot;
import com.parkflow.domain.ParkingSpaceSnapshot;
import com.parkflow.domain.ParkingSpaceState;
import com.parkflow.domain.SpaceSummary;
import com.parkflow.exception.ParkingException;
import com.parkflow.exception.ParkingFailure;
import com.parkflow.persistence.entity.ParkingSpaceEntity;
import com.parkflow.persistence.repository.FloorSpaceCount;
import com.parkflow.persistence.repository.ParkingSessionRepository;
import com.parkflow.persistence.repository.ParkingSpaceRepository;
import com.parkflow.service.ParkingService;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

/** MySQL-backed regression tests. Never uses or resets the development database. */
@Testcontainers
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.MOCK,
    properties = "parkflow.admin.key=test-admin-key"
)
@AutoConfigureMockMvc
@Import(ParkingPersistenceIntegrationTest.FixedClockConfig.class)
@Execution(ExecutionMode.SAME_THREAD)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ParkingPersistenceIntegrationTest {
    private static final String ADMIN_AUTH = "Bearer test-admin-key";
    private static final int LOT_ID = 1;
    private static final String PLATE_A = "123가4567";
    private static final String PLATE_B = "123나4567";
    private static final String PLATE_C = "123다4567";
    private static final Instant NOW = Instant.parse("2026-11-05T10:00:00Z");

    @Container
    @ServiceConnection
    static final MySQLContainer mysql = new MySQLContainer("mysql:8.4")
        .withDatabaseName("parkflow_test")
        .withUsername("test")
        .withPassword("test")
        .withEnv("TZ", "UTC")
        .withUrlParam("connectionTimeZone", "UTC")
        .withUrlParam("forceConnectionTimeZoneToSession", "true");

    @TestConfiguration(proxyBeanMethods = false)
    static class FixedClockConfig {
        @Bean
        @Primary
        Clock integrationTestClock() {
            return Clock.fixed(NOW, ZoneOffset.UTC);
        }
    }

    @Autowired private ParkingService parkingService;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private ParkingSpaceRepository parkingSpaceRepo;
    @Autowired private ParkingSessionRepository parkingSessionRepo;
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private MockMvc mockMvc;
    @PersistenceContext private EntityManager entityManager;

    @BeforeEach
    void resetDatabase() {
        assertTestDatabase(jdbcTemplate);
        jdbcTemplate.update("DELETE FROM parking_session");
        jdbcTemplate.update("UPDATE parking_lot SET next_session_id = 1 WHERE lot_id = 1");
    }

    private static void assertTestDatabase(JdbcTemplate jdbc) {
        assertEquals("parkflow_test", jdbc.queryForObject("SELECT DATABASE()", String.class));
        // Check the actual JDBC connection, not just the configured URL or database name.
        String url = jdbc.execute((org.springframework.jdbc.core.ConnectionCallback<String>)
            connection -> connection.getMetaData().getURL());
        assertNotNull(url);
        assertTrue(url.startsWith("jdbc:mysql://" + mysql.getHost() + ":"
            + mysql.getMappedPort(3306) + "/parkflow_test"), "Unexpected test datasource: " + url);
    }

    private long count(String sql) {
        return jdbcTemplate.queryForObject(sql, Long.class);
    }

    private long sessionCount() {
        return count("SELECT COUNT(*) FROM parking_session WHERE lot_id = 1");
    }

    private long nextSessionId() {
        return count("SELECT next_session_id FROM parking_lot WHERE lot_id = 1");
    }

    private static Map<Integer, Long> floorCounts(List<FloorSpaceCount> counts) {
        return counts.stream().collect(Collectors.toMap(
            FloorSpaceCount::getFloorNumber, FloorSpaceCount::getSpaceCount));
    }

    private void assertFailure(ParkingFailure failure, Runnable action) {
        assertEquals(failure, assertThrows(ParkingException.class, action::run).getFailure());
    }

    private void assertMysqlError(int expectedErrorCode, Runnable operation) {
        // JDBC and JPA/transaction-commit failures may have different outer wrappers.
        RuntimeException exception = assertThrows(RuntimeException.class, operation::run);
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sql) {
                for (SQLException current = sql; current != null; current = current.getNextException()) {
                    if (current.getErrorCode() == expectedErrorCode) {
                        return;
                    }
                }
            }
        }
        fail("Expected MySQL error " + expectedErrorCode, exception);
    }

    private void insertActiveSession(long sessionId, int spaceId, String plateNumber) {
        jdbcTemplate.update("""
            INSERT INTO parking_session
                (lot_id, session_id, space_id, plate_number, entry_time)
            VALUES (1, ?, ?, ?, CURRENT_TIMESTAMP(6))
            """, sessionId, spaceId, plateNumber);
    }

    // 8-2: Environment and initialization (1)

    @Test
    void initializesDatabaseSuccessfully() {
        assertTestDatabase(jdbcTemplate);
        assertEquals(2L, count("SELECT COUNT(*) FROM flyway_schema_history WHERE success = 1"));
        assertEquals(1L, count("SELECT COUNT(*) FROM parking_lot"));
        assertEquals(3L, count("SELECT COUNT(*) FROM parking_floor WHERE lot_id = 1"));
        assertEquals(45L, count("SELECT COUNT(*) FROM parking_space WHERE lot_id = 1"));
        assertEquals(0L, sessionCount());
        assertEquals(1L, nextSessionId());
        assertEquals(new SpaceSummary(45, 0, 45), parkingService.getSpaceSummary(LOT_ID));
    }

    // 8-3: Repository and projection tests (7)

    @Test
    void countsTotalParkingSpaces() {
        assertEquals(45L, parkingSpaceRepo.countById_LotId(LOT_ID));
    }

    @Test
    void countsTotalSpacesByFloor() {
        assertEquals(Map.of(1, 15L, 2, 15L, 3, 15L),
            floorCounts(parkingSpaceRepo.countSpacesByFloor(LOT_ID)));
    }

    @Test
    void returnsEmptyOccupiedCountsWhenNoVehiclesParked() {
        assertEquals(List.of(), parkingSessionRepo.countOccupiedSpacesByFloor(LOT_ID));
    }

    @Test
    void countsOccupiedSpacesByFloor() {
        parkingService.enterVehicle(LOT_ID, PLATE_A);
        parkingService.enterVehicle(LOT_ID, PLATE_B);
        assertEquals(Map.of(1, 2L),
            floorCounts(parkingSessionRepo.countOccupiedSpacesByFloor(LOT_ID)));
    }

    @Test
    void findsFirstAvailableSpace() {
        List<ParkingSpaceEntity> available =
            parkingSpaceRepo.findAvailableSpacesByLotId(LOT_ID, PageRequest.of(0, 1));
        assertEquals(1, available.size());
        assertEquals(1, available.getFirst().getId().getSpaceId());
        parkingService.enterVehicle(LOT_ID, PLATE_A);
        available = parkingSpaceRepo.findAvailableSpacesByLotId(LOT_ID, PageRequest.of(0, 1));
        assertEquals(1, available.size());
        assertEquals(2, available.getFirst().getId().getSpaceId());
    }

    @Test
    void findsOccupiedSpaceIdsByFloor() {
        parkingService.enterVehicle(LOT_ID, PLATE_A);
        parkingService.enterVehicle(LOT_ID, PLATE_B);
        assertEquals(Set.of(1, 2), parkingSessionRepo.findOccupiedSpaceIdsByFloor(LOT_ID, 1));
        assertEquals(Set.of(), parkingSessionRepo.findOccupiedSpaceIdsByFloor(LOT_ID, 2));
    }

    @Test
    void returnsCorrectFloorSummaries() {
        parkingService.enterVehicle(LOT_ID, PLATE_A);
        assertEquals(List.of(
            new FloorSummary(1, new SpaceSummary(15, 1, 14)),
            new FloorSummary(2, new SpaceSummary(15, 0, 15)),
            new FloorSummary(3, new SpaceSummary(15, 0, 15))
        ), parkingService.getFloorSummaries(LOT_ID));
    }

    // 8-4: Entry, exit and space reuse (5 previous + 2 additional)

    @Test
    void persistsParkingSessionOnEntry() {
        assertEquals(new ParkingEntryResult(1L, 1, 1), parkingService.enterVehicle(LOT_ID, PLATE_A));
        ParkingSessionSnapshot session = parkingService.getParkingSession(LOT_ID, 1L);
        assertEquals(new ParkingSessionSnapshot(1L, PLATE_A, NOW, null, null, 1, 1), session);
        assertEquals(new SpaceSummary(45, 1, 44), parkingService.getSpaceSummary(LOT_ID));
        assertEquals(2L, nextSessionId());
        assertEquals(1L, sessionCount());
        assertEquals(1L, count("SELECT COUNT(*) FROM parking_session WHERE active_space_id = 1"));
    }

    @Test
    void persistsCompletedSessionOnExit() {
        parkingService.enterVehicle(LOT_ID, PLATE_A);
        assertEquals(new ParkingExitResult(0L, 0L), parkingService.exitVehicle(LOT_ID, PLATE_A));
        ParkingSessionSnapshot session = parkingService.getParkingSession(LOT_ID, 1L);
        assertEquals(NOW, session.exitTime());
        assertEquals(0L, session.parkingFeeKrw());
        assertEquals(new SpaceSummary(45, 0, 45), parkingService.getSpaceSummary(LOT_ID));
        assertEquals(1L, count("SELECT COUNT(*) FROM parking_session WHERE exit_time IS NOT NULL"));
        assertEquals(0L, count("""
            SELECT COUNT(*) FROM parking_session
            WHERE active_plate_number IS NOT NULL OR active_space_id IS NOT NULL
            """));
    }

    @Test
    void reusesReleasedParkingSpace() {
        parkingService.enterVehicle(LOT_ID, PLATE_A);
        parkingService.enterVehicle(LOT_ID, PLATE_B);
        parkingService.exitVehicle(LOT_ID, PLATE_A);
        assertEquals(new ParkingEntryResult(3L, 1, 1), parkingService.enterVehicle(LOT_ID, PLATE_C));
        assertEquals(new SpaceSummary(45, 2, 43), parkingService.getSpaceSummary(LOT_ID));
        List<ParkingSpaceSnapshot> spaces = parkingService.getFloorSpaces(LOT_ID, 1);
        assertEquals(new ParkingSpaceSnapshot(1, 1, 1, ParkingSpaceState.OCCUPIED), spaces.get(0));
        assertEquals(new ParkingSpaceSnapshot(2, 1, 2, ParkingSpaceState.OCCUPIED), spaces.get(1));
        assertEquals(3L, sessionCount());
    }

    @Test
    void rejectsDuplicateEntryWithoutChangingState() {
        parkingService.enterVehicle(LOT_ID, PLATE_A);
        assertFailure(ParkingFailure.VEHICLE_ALREADY_PARKED,
            () -> parkingService.enterVehicle(LOT_ID, PLATE_A));
        assertEquals(new SpaceSummary(45, 1, 44), parkingService.getSpaceSummary(LOT_ID));
        assertEquals(1L, sessionCount());
        assertEquals(2L, nextSessionId());
    }

    @Test
    void allowsVehicleToReenterAfterExit() {
        parkingService.enterVehicle(LOT_ID, PLATE_A);
        parkingService.exitVehicle(LOT_ID, PLATE_A);
        parkingService.enterVehicle(LOT_ID, PLATE_A);
        List<ParkingSessionSnapshot> history = parkingService.getParkingHistory(LOT_ID, PLATE_A);
        assertEquals(2, history.size());
        // Fixed clock gives equal entry times: verify the session-ID tie breaker.
        assertEquals(2L, history.get(0).sessionId());
        assertNull(history.get(0).exitTime());
        assertEquals(1L, history.get(1).sessionId());
        assertNotNull(history.get(1).exitTime());
        assertEquals(new SpaceSummary(45, 1, 44), parkingService.getSpaceSummary(LOT_ID));
    }

    @Test
    void persistsNonzeroParkingFee() {
        parkingService.enterVehicle(LOT_ID, PLATE_A);
        jdbcTemplate.update("""
            UPDATE parking_session SET entry_time = DATE_SUB(entry_time, INTERVAL 95 MINUTE)
            WHERE lot_id = 1 AND session_id = 1
            """);
        assertEquals(new ParkingExitResult(95L, 7000L), parkingService.exitVehicle(LOT_ID, PLATE_A));
        assertEquals(7000L, parkingService.getParkingSession(LOT_ID, 1L).parkingFeeKrw());
        assertEquals(7000L, count("SELECT parking_fee_krw FROM parking_session WHERE lot_id = 1 AND session_id = 1"));
    }

    @Test
    void rejectsRepeatedExitWithoutChangingCompletedSession() {
        parkingService.enterVehicle(LOT_ID, PLATE_A);
        parkingService.exitVehicle(LOT_ID, PLATE_A);
        ParkingSessionSnapshot completed = parkingService.getParkingSession(LOT_ID, 1L);
        assertFailure(ParkingFailure.SESSION_ALREADY_CLOSED,
            () -> parkingService.exitVehicle(LOT_ID, PLATE_A));
        assertEquals(completed, parkingService.getParkingSession(LOT_ID, 1L));
        assertEquals(new SpaceSummary(45, 0, 45), parkingService.getSpaceSummary(LOT_ID));
    }

    // 8-5: Database constraints (6)

    @Test
    void rejectsDuplicateActivePlateAtDatabaseLevel() {
        parkingService.enterVehicle(LOT_ID, PLATE_A);
        assertMysqlError(1062, () -> insertActiveSession(2L, 2, PLATE_A));
        assertEquals(1L, sessionCount());
    }

    @Test
    void rejectsDuplicateActiveSpaceAtDatabaseLevel() {
        parkingService.enterVehicle(LOT_ID, PLATE_A);
        assertMysqlError(1062, () -> insertActiveSession(2L, 1, PLATE_B));
        assertEquals(1L, sessionCount());
    }

    @Test
    void rejectsSessionWithNonexistentParkingSpace() {
        assertMysqlError(1452, () -> insertActiveSession(1L, 999, PLATE_A));
        assertEquals(0L, sessionCount());
    }

    @Test
    void rejectsInconsistentExitInformation() {
        parkingService.enterVehicle(LOT_ID, PLATE_A);
        assertMysqlError(3819, () -> jdbcTemplate.update("""
            UPDATE parking_session SET exit_time = entry_time
            WHERE lot_id = 1 AND session_id = 1
            """));
        assertMysqlError(3819, () -> jdbcTemplate.update("""
            UPDATE parking_session SET parking_fee_krw = 1000
            WHERE lot_id = 1 AND session_id = 1
            """));
        assertActiveSessionUnchanged();
    }

    @Test
    void rejectsNegativeParkingFee() {
        parkingService.enterVehicle(LOT_ID, PLATE_A);
        assertMysqlError(3819, () -> jdbcTemplate.update("""
            UPDATE parking_session SET exit_time = entry_time, parking_fee_krw = -1000
            WHERE lot_id = 1 AND session_id = 1
            """));
        assertActiveSessionUnchanged();
    }

    @Test
    void rejectsExitBeforeEntry() {
        parkingService.enterVehicle(LOT_ID, PLATE_A);
        assertMysqlError(3819, () -> jdbcTemplate.update("""
            UPDATE parking_session SET exit_time = DATE_SUB(entry_time, INTERVAL 1 SECOND), parking_fee_krw = 0
            WHERE lot_id = 1 AND session_id = 1
            """));
        assertActiveSessionUnchanged();
    }

    private void assertActiveSessionUnchanged() {
        ParkingSessionSnapshot session = parkingService.getParkingSession(LOT_ID, 1L);
        assertNull(session.exitTime());
        assertNull(session.parkingFeeKrw());
        assertEquals(new SpaceSummary(45, 1, 44), parkingService.getSpaceSummary(LOT_ID));
    }

    // 8-6: Rollback (3)

    @Test
    void rollsBackSessionAndCounterOnEntryFailure() {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        IllegalStateException forcedFailure = new IllegalStateException("Forced entry failure");
        IllegalStateException actual = assertThrows(IllegalStateException.class,
            () -> tx.executeWithoutResult(status -> {
                parkingService.enterVehicle(LOT_ID, PLATE_A);
                entityManager.flush();
                assertEquals(1L, sessionCount());
                assertEquals(2L, nextSessionId());
                throw forcedFailure;
            }));
        assertSame(forcedFailure, actual);
        assertEquals(0L, sessionCount());
        assertEquals(1L, nextSessionId());
        assertEquals(new SpaceSummary(45, 0, 45), parkingService.getSpaceSummary(LOT_ID));
        assertEquals(new ParkingEntryResult(1L, 1, 1), parkingService.enterVehicle(LOT_ID, PLATE_A));
    }

    @Test
    void rollsBackExitAndPreservesActiveSession() {
        parkingService.enterVehicle(LOT_ID, PLATE_A);
        ParkingSessionSnapshot original = parkingService.getParkingSession(LOT_ID, 1L);
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        IllegalStateException forcedFailure = new IllegalStateException("Forced exit failure");
        IllegalStateException actual = assertThrows(IllegalStateException.class,
            () -> tx.executeWithoutResult(status -> {
                parkingService.exitVehicle(LOT_ID, PLATE_A);
                entityManager.flush();
                assertEquals(1L, count("""
                    SELECT COUNT(*) FROM parking_session WHERE lot_id = 1 AND session_id = 1
                      AND exit_time IS NOT NULL AND parking_fee_krw IS NOT NULL
                      AND active_space_id IS NULL AND active_plate_number IS NULL
                    """));
                throw forcedFailure;
            }));
        assertSame(forcedFailure, actual);
        assertEquals(original, parkingService.getParkingSession(LOT_ID, 1L));
        assertEquals(new SpaceSummary(45, 1, 44), parkingService.getSpaceSummary(LOT_ID));
        assertEquals(Set.of(1), parkingSessionRepo.findOccupiedSpaceIdsByFloor(LOT_ID, 1));
        parkingService.exitVehicle(LOT_ID, PLATE_A);
        assertEquals(new SpaceSummary(45, 0, 45), parkingService.getSpaceSummary(LOT_ID));
    }

    @Test
    void rollsBackEntryWhenDatabaseInsertFails() {
        // Deliberately corrupt the counter/session relationship to force a primary-key collision.
        jdbcTemplate.update("""
            INSERT INTO parking_session
                (lot_id, session_id, space_id, plate_number, entry_time, exit_time, parking_fee_krw)
            VALUES (1, 1, 1, ?, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6), 0)
            """, PLATE_A);
        assertMysqlError(1062, () -> parkingService.enterVehicle(LOT_ID, PLATE_B));
        assertEquals(1L, sessionCount());
        assertEquals(1L, nextSessionId());
        assertEquals(new SpaceSummary(45, 0, 45), parkingService.getSpaceSummary(LOT_ID));
        assertEquals(List.of(), parkingService.getParkingHistory(LOT_ID, PLATE_B));
        assertEquals(PLATE_A, parkingService.getParkingSession(LOT_ID, 1L).plateNumber());
    }

    // 8-7: Concurrent service calls in independent transactions (4)

    private record EntryAttempt(ParkingEntryResult result, ParkingFailure failure) {}

    private EntryAttempt attemptEntry(String plate) {
        try {
            return new EntryAttempt(parkingService.enterVehicle(LOT_ID, plate), null);
        } catch (ParkingException exception) {
            return new EntryAttempt(null, exception.getFailure());
        }
    }

    private static String plate(int number) {
        return String.format(Locale.ROOT, "123가%04d", number);
    }

    private static <T> List<T> concurrently(List<Callable<T>> operations) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(operations.size());
        CountDownLatch ready = new CountDownLatch(operations.size());
        CountDownLatch start = new CountDownLatch(1);
        List<Future<T>> futures = new ArrayList<>();
        try {
            for (Callable<T> operation : operations) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    if (!start.await(10, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("Concurrent start timed out");
                    }
                    return operation.call();
                }));
            }
            assertTrue(ready.await(10, TimeUnit.SECONDS), "Workers did not become ready");
            start.countDown();
            List<T> results = new ArrayList<>();
            for (Future<T> future : futures) {
                results.add(future.get(30, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            start.countDown();
            for (Future<T> future : futures) {
                if (!future.isDone()) future.cancel(true);
            }
            pool.shutdownNow();
            assertTrue(pool.awaitTermination(60, TimeUnit.SECONDS), "Concurrent workers did not terminate");
        }
    }

    @Test
    void concurrentEntriesAllocateDistinctSpacesAndSessionIds() throws Exception {
        List<Callable<ParkingEntryResult>> operations = IntStream.range(0, 16)
            .mapToObj(i -> (Callable<ParkingEntryResult>) () -> parkingService.enterVehicle(LOT_ID, plate(i)))
            .toList();
        List<ParkingEntryResult> results = concurrently(operations);
        Set<Long> expectedIds = LongStream.rangeClosed(1, 16).boxed().collect(Collectors.toSet());
        assertEquals(expectedIds, results.stream().map(ParkingEntryResult::sessionId).collect(Collectors.toSet()));
        Set<Integer> assigned = new HashSet<>();
        for (ParkingEntryResult result : results) {
            int space = (result.floorNumber() - 1) * 15 + result.spaceNumber();
            assertTrue(assigned.add(space), "Duplicate assignment: " + space);
        }
        assertEquals(IntStream.rangeClosed(1, 16).boxed().collect(Collectors.toSet()), assigned);
        assertEquals(new SpaceSummary(45, 16, 29), parkingService.getSpaceSummary(LOT_ID));
        assertEquals(Map.of(1, 15L, 2, 1L), floorCounts(parkingSessionRepo.countOccupiedSpacesByFloor(LOT_ID)));
        assertEquals(16L, sessionCount());
        assertEquals(16L, count("SELECT COUNT(DISTINCT active_space_id) FROM parking_session WHERE lot_id = 1"));
        assertEquals(16L, count("SELECT COUNT(DISTINCT active_plate_number) FROM parking_session WHERE lot_id = 1"));
        assertEquals(17L, nextSessionId());
    }

    @Test
    void concurrentDuplicateEntriesAllowOnlyOneActiveSession() throws Exception {
        List<Callable<EntryAttempt>> operations = IntStream.range(0, 8)
            .mapToObj(i -> (Callable<EntryAttempt>) () -> attemptEntry(PLATE_A)).toList();
        List<EntryAttempt> results = concurrently(operations);
        assertEquals(1L, results.stream().filter(r -> r.result() != null).count());
        assertEquals(7L, results.stream().filter(r -> r.failure() == ParkingFailure.VEHICLE_ALREADY_PARKED).count());
        assertEquals(1L, sessionCount());
        assertEquals(2L, nextSessionId());
        assertEquals(new SpaceSummary(45, 1, 44), parkingService.getSpaceSummary(LOT_ID));
    }

    @Test
    void concurrentEntriesCompetingForLastSpaceDoNotOverbook() throws Exception {
        for (int i = 0; i < 44; i++) {
            parkingService.enterVehicle(LOT_ID, plate(i));
        }
        assertEquals(new SpaceSummary(45, 44, 1), parkingService.getSpaceSummary(LOT_ID));
        List<Callable<EntryAttempt>> operations = List.of(
            () -> attemptEntry(PLATE_A), () -> attemptEntry(PLATE_B));
        List<EntryAttempt> results = concurrently(operations);
        assertEquals(1L, results.stream().filter(r -> r.result() != null).count());
        assertEquals(1L, results.stream().filter(r -> r.failure() == ParkingFailure.LOT_FULL).count());
        ParkingEntryResult winner = results.stream().map(EntryAttempt::result)
            .filter(java.util.Objects::nonNull).findFirst().orElseThrow();
        assertEquals(new ParkingEntryResult(45L, 3, 15), winner);
        assertEquals(new SpaceSummary(45, 45, 0), parkingService.getSpaceSummary(LOT_ID));
        assertEquals(45L, sessionCount());
        assertEquals(46L, nextSessionId());
        assertEquals(45L, count("SELECT COUNT(DISTINCT active_space_id) FROM parking_session WHERE lot_id = 1"));
        assertFailure(ParkingFailure.LOT_FULL, () -> parkingService.enterVehicle(LOT_ID, PLATE_C));
        assertEquals(46L, nextSessionId());
    }

    @Test
    void concurrentExitRequestsCloseSessionOnlyOnce() throws Exception {
        parkingService.enterVehicle(LOT_ID, PLATE_A);
        Callable<String> exit = () -> {
            try {
                parkingService.exitVehicle(LOT_ID, PLATE_A);
                return "SUCCESS";
            } catch (ParkingException exception) {
                return exception.getFailure().name();
            }
        };
        List<String> results = concurrently(List.of(exit, exit));
        assertEquals(1L, results.stream().filter("SUCCESS"::equals).count());
        assertEquals(1L, results.stream().filter(ParkingFailure.SESSION_ALREADY_CLOSED.name()::equals).count());
        assertEquals(new SpaceSummary(45, 0, 45), parkingService.getSpaceSummary(LOT_ID));
        assertEquals(1L, sessionCount());
        assertNotNull(parkingService.getParkingSession(LOT_ID, 1L).exitTime());
        assertEquals(2L, nextSessionId());
    }

    // 8-8: New application context against the same database (1)

    @Test
    void freshApplicationContextPreservesSessionsCounterAndInitialization() {
        parkingService.enterVehicle(LOT_ID, PLATE_A);
        parkingService.exitVehicle(LOT_ID, PLATE_A);
        parkingService.enterVehicle(LOT_ID, PLATE_B);
        ParkingSessionSnapshot closed = parkingService.getParkingSession(LOT_ID, 1L);
        ParkingSessionSnapshot active = parkingService.getParkingSession(LOT_ID, 2L);
        assertEquals(3L, nextSessionId());

        // A second, independently initialized application context connects to the same
        // running container. It does not inherit @ServiceConnection or the test clock.
        // Explicit command-line connection settings override the development configuration.
        try (ConfigurableApplicationContext fresh = new SpringApplicationBuilder(ParkFlowApplication.class)
                .web(WebApplicationType.NONE)
                .run("--spring.datasource.url=" + mysql.getJdbcUrl(),
                     "--spring.datasource.username=" + mysql.getUsername(),
                     "--spring.datasource.password=" + mysql.getPassword(),
                     "--spring.jpa.hibernate.ddl-auto=validate",
                     "--spring.flyway.enabled=true",
                     "--parkflow.admin.key=test-admin-key")) {
            JdbcTemplate freshJdbc = fresh.getBean(JdbcTemplate.class);
            assertTestDatabase(freshJdbc);
            ParkingService freshService = fresh.getBean(ParkingService.class);
            assertEquals(closed, freshService.getParkingSession(LOT_ID, 1L));
            assertEquals(active, freshService.getParkingSession(LOT_ID, 2L));
            assertEquals(List.of(closed), freshService.getParkingHistory(LOT_ID, PLATE_A));
            assertEquals(List.of(active), freshService.getParkingHistory(LOT_ID, PLATE_B));
            assertEquals(new SpaceSummary(45, 1, 44), freshService.getSpaceSummary(LOT_ID));
            assertEquals(2L, freshJdbc.queryForObject("SELECT COUNT(*) FROM flyway_schema_history WHERE success = 1", Long.class));
            assertEquals(3L, freshJdbc.queryForObject("SELECT next_session_id FROM parking_lot WHERE lot_id = 1", Long.class));
            assertEquals(3L, freshJdbc.queryForObject("SELECT COUNT(*) FROM parking_floor WHERE lot_id = 1", Long.class));
            assertEquals(45L, freshJdbc.queryForObject("SELECT COUNT(*) FROM parking_space WHERE lot_id = 1", Long.class));
            assertEquals(new ParkingEntryResult(3L, 1, 2), freshService.enterVehicle(LOT_ID, PLATE_C));
        }
        assertEquals(4L, nextSessionId());
        assertEquals(3L, sessionCount());
    }

    // HTTP regression: replaces the six legacy ParkingFlowIntegrationTest scenarios (6)

    private static String plateJson(String plate) {
        return "{\"plate_number\":\"" + plate + "\"}";
    }

    @Test
    void getSpaceSummary_returnsInitialState() throws Exception {
        mockMvc.perform(get("/lots/1/space/summary"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.total_space_count").value(45))
            .andExpect(jsonPath("$.occupied_space_count").value(0))
            .andExpect(jsonPath("$.available_space_count").value(45));
        mockMvc.perform(get("/lots/1/floors")
                .header("Authorization", ADMIN_AUTH))
            .andExpect(status().isOk())
            .andExpect(header().string("Cache-Control", "no-store"))
            .andExpect(jsonPath("$.length()").value(3))
            .andExpect(jsonPath("$[0].space_summary.total_space_count").value(15))
            .andExpect(jsonPath("$[0].space_summary.occupied_space_count").value(0));
        mockMvc.perform(get("/lots/1/floors/1/spaces")
                .header("Authorization", ADMIN_AUTH))
            .andExpect(status().isOk())
            .andExpect(header().string("Cache-Control", "no-store"))
            .andExpect(jsonPath("$.length()").value(15))
            .andExpect(jsonPath("$[0].current_state").value("AVAILABLE"));
    }

    @Test
    void parkingWorkFlow_entryAndExit_updatesSpaceCount() throws Exception {
        mockMvc.perform(post("/lots/1/parking_sessions").contentType(MediaType.APPLICATION_JSON)
                .content(plateJson(PLATE_A)))
            .andExpect(status().isCreated())
            .andExpect(header().string("Location", "/lots/1/parking_sessions/1"))
            .andExpect(jsonPath("$.session_id").value(1))
            .andExpect(jsonPath("$.floor_number").value(1))
            .andExpect(jsonPath("$.space_number").value(1));
        mockMvc.perform(get("/lots/1/space/summary"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.occupied_space_count").value(1))
            .andExpect(jsonPath("$.available_space_count").value(44));
        mockMvc.perform(get("/lots/1/floors")
                .header("Authorization", ADMIN_AUTH))
            .andExpect(status().isOk())
            .andExpect(header().string("Cache-Control", "no-store"))
            .andExpect(jsonPath("$[0].space_summary.occupied_space_count").value(1));
        mockMvc.perform(get("/lots/1/floors/1/spaces")
                .header("Authorization", ADMIN_AUTH))
            .andExpect(status().isOk())
            .andExpect(header().string("Cache-Control", "no-store"))
            .andExpect(jsonPath("$[0].current_state").value("OCCUPIED"));
        mockMvc.perform(post("/lots/1/parking_sessions/exit").contentType(MediaType.APPLICATION_JSON)
                .content(plateJson(PLATE_A)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.parking_fee_krw").value(0));
        mockMvc.perform(get("/lots/1/space/summary"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.occupied_space_count").value(0))
            .andExpect(jsonPath("$.available_space_count").value(45));
    }

    @Test
    void parkingWorkFlow_entryAndExit_updatesParkingSession() throws Exception {
        mockMvc.perform(post("/lots/1/parking_sessions").contentType(MediaType.APPLICATION_JSON)
                .content(plateJson(PLATE_A)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.session_id").value(1));
        mockMvc.perform(get("/lots/1/parking_sessions/1"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.plate_number").value(PLATE_A))
            .andExpect(jsonPath("$.entry_time").isNotEmpty())
            .andExpect(jsonPath("$.exit_time").isEmpty())
            .andExpect(jsonPath("$.parking_fee_krw").isEmpty());
        mockMvc.perform(post("/lots/1/parking_sessions/exit").contentType(MediaType.APPLICATION_JSON)
                .content(plateJson(PLATE_A)))
            .andExpect(status().isOk());
        mockMvc.perform(get("/lots/1/parking_sessions/1"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.plate_number").value(PLATE_A))
            .andExpect(jsonPath("$.entry_time").isNotEmpty())
            .andExpect(jsonPath("$.exit_time").isNotEmpty())
            .andExpect(jsonPath("$.parking_fee_krw").value(0));
        mockMvc.perform(get("/lots/1/parking_sessions").queryParam("plate_number", PLATE_A))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(1))
            .andExpect(jsonPath("$[0].session_id").value(1))
            .andExpect(jsonPath("$[0].plate_number").value(PLATE_A));
    }

    @Test
    void duplicatedEntry_doesNotModifyParkingState() throws Exception {
        mockMvc.perform(post("/lots/1/parking_sessions").contentType(MediaType.APPLICATION_JSON)
                .content(plateJson(PLATE_A)))
            .andExpect(status().isCreated());
        mockMvc.perform(post("/lots/1/parking_sessions").contentType(MediaType.APPLICATION_JSON)
                .content(plateJson(PLATE_A)))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.error_code").value("VEHICLE_ALREADY_PARKED"));
        mockMvc.perform(get("/lots/1/space/summary"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.occupied_space_count").value(1))
            .andExpect(jsonPath("$.available_space_count").value(44));
        mockMvc.perform(get("/lots/1/parking_sessions").queryParam("plate_number", PLATE_A))
            .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
        mockMvc.perform(post("/lots/1/parking_sessions/exit").contentType(MediaType.APPLICATION_JSON)
                .content(plateJson(PLATE_A)))
            .andExpect(status().isOk());
        assertEquals(new SpaceSummary(45, 0, 45), parkingService.getSpaceSummary(LOT_ID));
    }

    @Test
    void exitNotParkedVehicle_doesNotModifyParkingState() throws Exception {
        mockMvc.perform(post("/lots/1/parking_sessions").contentType(MediaType.APPLICATION_JSON)
                .content(plateJson(PLATE_A)))
            .andExpect(status().isCreated());
        mockMvc.perform(post("/lots/1/parking_sessions/exit").contentType(MediaType.APPLICATION_JSON)
                .content(plateJson(PLATE_B)))
            .andExpect(status().isNotFound());
        mockMvc.perform(get("/lots/1/space/summary"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.occupied_space_count").value(1))
            .andExpect(jsonPath("$.available_space_count").value(44));
        mockMvc.perform(get("/lots/1/parking_sessions/1"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.plate_number").value(PLATE_A))
            .andExpect(jsonPath("$.exit_time").isEmpty());
        mockMvc.perform(post("/lots/1/parking_sessions/exit").contentType(MediaType.APPLICATION_JSON)
                .content(plateJson(PLATE_A)))
            .andExpect(status().isOk());
        assertEquals(new SpaceSummary(45, 0, 45), parkingService.getSpaceSummary(LOT_ID));
    }

    @Test
    void enterInvalidPlateNumber_doesNotModifyParkingState() throws Exception {
        mockMvc.perform(post("/lots/1/parking_sessions").contentType(MediaType.APPLICATION_JSON)
                .content(plateJson("ABC123")))
            .andExpect(status().isBadRequest());
        mockMvc.perform(get("/lots/1/space/summary"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.occupied_space_count").value(0))
            .andExpect(jsonPath("$.available_space_count").value(45));
        assertEquals(0L, sessionCount());
        assertEquals(1L, nextSessionId());
    }

    @Test
    void concurrentEntryAndExitPreserveParkingCapacity() throws Exception {
        for (int i = 0; i < 45; i++) {
            parkingService.enterVehicle(LOT_ID, plate(i));
        }

        assertEquals(
            new SpaceSummary(45, 45, 0),
            parkingService.getSpaceSummary(LOT_ID)
        );

        List<Callable<EntryAttempt>> operations = List.of(
            () -> attemptEntry(PLATE_A),
            () -> {
                parkingService.exitVehicle(LOT_ID, plate(0));
                return new EntryAttempt(null, null);
            }
        );

        List<EntryAttempt> results = concurrently(operations);
        EntryAttempt entry = results.getFirst();

        assertNotNull(
            parkingService.getParkingSession(LOT_ID, 1L).exitTime()
        );

        if (entry.result() != null) {
            assertEquals(
                new ParkingEntryResult(46L, 1, 1),
                entry.result()
            );

            assertEquals(
                new SpaceSummary(45, 45, 0),
                parkingService.getSpaceSummary(LOT_ID)
            );

            assertEquals(46L, sessionCount());
            assertEquals(47L, nextSessionId());

        } else {
            assertEquals(ParkingFailure.LOT_FULL, entry.failure());

            assertEquals(
                new SpaceSummary(45, 44, 1),
                parkingService.getSpaceSummary(LOT_ID)
            );

            assertEquals(45L, sessionCount());
            assertEquals(46L, nextSessionId());
        }

        assertEquals(
            count("""
                SELECT COUNT(*)
                FROM parking_session
                WHERE lot_id = 1 AND exit_time IS NULL
                """),
            count("""
                SELECT COUNT(DISTINCT active_space_id)
                FROM parking_session
                WHERE lot_id = 1
                """)
        );
    }

    @Test
    void lockTimeoutReturnsServiceUnavailableWithoutChangingState() {
        TransactionTemplate tx =
            new TransactionTemplate(transactionManager);

        ExecutorService pool = Executors.newSingleThreadExecutor();

        try {
            tx.executeWithoutResult(status -> {

                Integer lockedLot = jdbcTemplate.queryForObject("""
                    SELECT lot_id
                    FROM parking_lot
                    WHERE lot_id = 1
                    FOR UPDATE
                    """, Integer.class);

                assertEquals(LOT_ID, lockedLot);

                Future<?> request = pool.submit(() -> {
                    mockMvc.perform(
                        post("/lots/1/parking_sessions")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(plateJson(PLATE_A))
                    )
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.error_code")
                        .value("PARKING_LOT_BUSY"));

                    return null;
                });

                assertDoesNotThrow(
                    () -> request.get(15, TimeUnit.SECONDS)
                );
            });

        } finally {
            pool.shutdownNow();

            assertDoesNotThrow(() ->
                assertTrue(pool.awaitTermination(
                    30, TimeUnit.SECONDS
                ))
            );
        }

        assertEquals(0L, sessionCount());
        assertEquals(1L, nextSessionId());

        assertEquals(
            new SpaceSummary(45, 0, 45),
            parkingService.getSpaceSummary(LOT_ID)
        );

        // Verify that normal operations resume after releasing the lock.
        assertEquals(
            new ParkingEntryResult(1L, 1, 1),
            parkingService.enterVehicle(LOT_ID, PLATE_A)
        );
    }

    @Test
    void uncommittedExitDoesNotExposeSpaceAsAvailable() {
        parkingService.enterVehicle(LOT_ID, PLATE_A);

        TransactionTemplate tx =
            new TransactionTemplate(transactionManager);

        ExecutorService pool = Executors.newSingleThreadExecutor();

        try {
            tx.executeWithoutResult(status -> {
                parkingService.exitVehicle(LOT_ID, PLATE_A);

                // Execute UPDATE before transaction commit.
                entityManager.flush();

                assertEquals(1L, count("""
                    SELECT COUNT(*)
                    FROM parking_session
                    WHERE lot_id = 1
                    AND session_id = 1
                    AND exit_time IS NOT NULL
                    """));

                Future<?> reader = pool.submit(() -> {

                    assertEquals(
                        new SpaceSummary(45, 1, 44),
                        parkingService.getSpaceSummary(LOT_ID)
                    );

                    assertEquals(
                        ParkingSpaceState.OCCUPIED,
                        parkingService.getFloorSpaces(LOT_ID, 1)
                            .getFirst()
                            .currentState()
                    );

                    assertNull(
                        parkingService.getParkingSession(LOT_ID, 1L)
                            .exitTime()
                    );

                    return null;
                });

                assertDoesNotThrow(
                    () -> reader.get(10, TimeUnit.SECONDS)
                );
            });

        } finally {
            pool.shutdownNow();

            assertDoesNotThrow(() ->
                assertTrue(pool.awaitTermination(
                    30, TimeUnit.SECONDS
                ))
            );
        }

        // The committed exit is now visible to other transactions.
        assertEquals(
            new SpaceSummary(45, 0, 45),
            parkingService.getSpaceSummary(LOT_ID)
        );

        assertEquals(
            ParkingSpaceState.AVAILABLE,
            parkingService.getFloorSpaces(LOT_ID, 1)
                .getFirst()
                .currentState()
        );

        assertNotNull(
            parkingService.getParkingSession(LOT_ID, 1L)
                .exitTime()
        );
    }

    // Phase 5: Administrator authentication (2)

    @Test
    void protectedReadsRequireAdminKeyWithoutChangingPersistentState() throws Exception {
        parkingService.enterVehicle(LOT_ID, PLATE_A);
        ParkingSessionSnapshot original = parkingService.getParkingSession(LOT_ID, 1L);

        for (String path : List.of(
                "/admin/auth/verify",
                "/lots/1/floors",
                "/lots/1/floors/1/spaces")) {
            mockMvc.perform(get(path))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", "Bearer"))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.error_code").value("ADMIN_KEY_INVALID"));

            mockMvc.perform(get(path).header("Authorization", "Bearer wrong-key"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", "Bearer"))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.error_code").value("ADMIN_KEY_INVALID"));
        }

        assertEquals(original, parkingService.getParkingSession(LOT_ID, 1L));
        assertEquals(1L, sessionCount());
        assertEquals(2L, nextSessionId());
        assertEquals(new SpaceSummary(45, 1, 44), parkingService.getSpaceSummary(LOT_ID));
    }

    @Test
    void verifyAdminKeyWithFullApplicationContext() throws Exception {
        mockMvc.perform(get("/admin/auth/verify").header("Authorization", ADMIN_AUTH))
            .andExpect(status().isNoContent())
            .andExpect(header().string("Cache-Control", "no-store"))
            .andExpect(content().string(""));
    }

    // Phase 5: Administrative mutations against the real MySQL database

    private static final String ADMIN_SESSION_PATH = "/lots/1/parking_sessions/1";

    private MockHttpServletRequestBuilder adminMutationRequest(String operation, String path) {
        return switch (operation) {
            case "plate" -> patch(path).contentType(MediaType.APPLICATION_JSON)
                .content(plateJson(PLATE_B));
            case "reallocate" -> post(path + "/reallocate");
            case "delete" -> delete(path);
            default -> throw new AssertionError("Unknown operation: " + operation);
        };
    }

    private String attemptMutation(Runnable operation) {
        try {
            operation.run();
            return "SUCCESS";
        } catch (ParkingException exception) {
            return exception.getFailure().name();
        }
    }

    // License plate correction

    @Test
    void adminCorrectsActivePlateAndExitUsesCorrectedPlate() throws Exception {
        parkingService.enterVehicle(LOT_ID, PLATE_A);

        mockMvc.perform(patch(ADMIN_SESSION_PATH).header("Authorization", ADMIN_AUTH)
                .contentType(MediaType.APPLICATION_JSON).content(plateJson(PLATE_B)))
            .andExpect(status().isOk())
            .andExpect(header().string("Cache-Control", "no-store"))
            .andExpect(jsonPath("$.session_id").value(1))
            .andExpect(jsonPath("$.plate_number").value(PLATE_B))
            .andExpect(jsonPath("$.entry_time").value(NOW.toString()))
            .andExpect(jsonPath("$.floor_number").value(1))
            .andExpect(jsonPath("$.space_number").value(1))
            .andExpect(jsonPath("$.exit_time").isEmpty());

        ParkingSessionSnapshot corrected = new ParkingSessionSnapshot(
            1L, PLATE_B, NOW, null, null, 1, 1);
        assertEquals(corrected, parkingService.getParkingSession(LOT_ID, 1L));
        assertEquals(List.of(), parkingService.getParkingHistory(LOT_ID, PLATE_A));
        assertEquals(List.of(corrected), parkingService.getParkingHistory(LOT_ID, PLATE_B));
        assertEquals(PLATE_B, jdbcTemplate.queryForObject("""
            SELECT active_plate_number FROM parking_session WHERE lot_id = 1 AND session_id = 1
            """, String.class));
        assertEquals(new SpaceSummary(45, 1, 44), parkingService.getSpaceSummary(LOT_ID));
        assertEquals(2L, nextSessionId());
        assertEquals(1L, sessionCount());

        assertFailure(ParkingFailure.SESSION_NOT_FOUND,
            () -> parkingService.exitVehicle(LOT_ID, PLATE_A));
        assertEquals(new ParkingExitResult(0L, 0L), parkingService.exitVehicle(LOT_ID, PLATE_B));
        assertEquals(NOW, parkingService.getParkingSession(LOT_ID, 1L).exitTime());
        assertEquals(new SpaceSummary(45, 0, 45), parkingService.getSpaceSummary(LOT_ID));
    }

    @Test
    void adminCorrectsCompletedPlateEvenWhenTargetPlateIsActive() throws Exception {
        parkingService.enterVehicle(LOT_ID, PLATE_A);
        jdbcTemplate.update("""
            UPDATE parking_session SET entry_time = DATE_SUB(entry_time, INTERVAL 95 MINUTE)
            WHERE lot_id = 1 AND session_id = 1
            """);
        parkingService.exitVehicle(LOT_ID, PLATE_A);
        ParkingSessionSnapshot original = parkingService.getParkingSession(LOT_ID, 1L);
        parkingService.enterVehicle(LOT_ID, PLATE_B);
        ParkingSessionSnapshot active = parkingService.getParkingSession(LOT_ID, 2L);

        mockMvc.perform(patch(ADMIN_SESSION_PATH).header("Authorization", ADMIN_AUTH)
                .contentType(MediaType.APPLICATION_JSON).content(plateJson(PLATE_B)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.plate_number").value(PLATE_B))
            .andExpect(jsonPath("$.parking_fee_krw").value(7000))
            .andExpect(jsonPath("$.exit_time").value(NOW.toString()));

        ParkingSessionSnapshot corrected = new ParkingSessionSnapshot(
            1L, PLATE_B, original.entryTime(), original.exitTime(), original.parkingFeeKrw(), 1, 1);
        assertEquals(corrected, parkingService.getParkingSession(LOT_ID, 1L));
        assertEquals(active, parkingService.getParkingSession(LOT_ID, 2L));
        assertEquals(List.of(active, corrected), parkingService.getParkingHistory(LOT_ID, PLATE_B));
        assertEquals(List.of(), parkingService.getParkingHistory(LOT_ID, PLATE_A));
        assertEquals(1L, count("SELECT COUNT(*) FROM parking_session WHERE active_plate_number IS NOT NULL"));
        assertEquals(new SpaceSummary(45, 1, 44), parkingService.getSpaceSummary(LOT_ID));
        assertEquals(2L, sessionCount());
        assertEquals(3L, nextSessionId());
    }

    @Test
    void adminCorrectingToSamePlatePreservesSessionAndCounter() {
        parkingService.enterVehicle(LOT_ID, PLATE_A);
        ParkingSessionSnapshot original = parkingService.getParkingSession(LOT_ID, 1L);
        assertEquals(original, parkingService.updatePlateNumber(LOT_ID, 1L, PLATE_A));
        assertEquals(original, parkingService.getParkingSession(LOT_ID, 1L));
        assertEquals(1L, sessionCount());
        assertEquals(2L, nextSessionId());
        assertEquals(new SpaceSummary(45, 1, 44), parkingService.getSpaceSummary(LOT_ID));
    }

    @Test
    void adminRejectsConflictingActivePlateWithoutChangingEitherSession() throws Exception {
        parkingService.enterVehicle(LOT_ID, PLATE_A);
        parkingService.enterVehicle(LOT_ID, PLATE_B);
        ParkingSessionSnapshot first = parkingService.getParkingSession(LOT_ID, 1L);
        ParkingSessionSnapshot second = parkingService.getParkingSession(LOT_ID, 2L);

        mockMvc.perform(patch(ADMIN_SESSION_PATH).header("Authorization", ADMIN_AUTH)
                .contentType(MediaType.APPLICATION_JSON).content(plateJson(PLATE_B)))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.error_code").value("VEHICLE_ALREADY_PARKED"));

        assertEquals(first, parkingService.getParkingSession(LOT_ID, 1L));
        assertEquals(second, parkingService.getParkingSession(LOT_ID, 2L));
        assertEquals(2L, sessionCount());
        assertEquals(3L, nextSessionId());
        assertEquals(new SpaceSummary(45, 2, 43), parkingService.getSpaceSummary(LOT_ID));
    }

    @Test
    void adminRejectsInvalidPlateWithoutChangingPersistentState() throws Exception {
        parkingService.enterVehicle(LOT_ID, PLATE_A);
        ParkingSessionSnapshot original = parkingService.getParkingSession(LOT_ID, 1L);

        mockMvc.perform(patch(ADMIN_SESSION_PATH).header("Authorization", ADMIN_AUTH)
                .contentType(MediaType.APPLICATION_JSON).content(plateJson("ABC123")))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.error_code").value("PLATE_NUMBER_INVALID"));
        assertFailure(ParkingFailure.PLATE_NUMBER_INVALID,
            () -> parkingService.updatePlateNumber(LOT_ID, 1L, "ABC123"));

        assertEquals(original, parkingService.getParkingSession(LOT_ID, 1L));
        assertEquals(1L, sessionCount());
        assertEquals(2L, nextSessionId());
        assertEquals(new SpaceSummary(45, 1, 44), parkingService.getSpaceSummary(LOT_ID));
    }

    // Parking space reallocation

    @Test
    void adminReallocatesToFirstAvailableSpaceAndReleasesPreviousSpace() throws Exception {
        parkingService.enterVehicle(LOT_ID, PLATE_A);
        parkingService.enterVehicle(LOT_ID, PLATE_B);
        ParkingSessionSnapshot original = parkingService.getParkingSession(LOT_ID, 1L);
        ParkingSessionSnapshot other = parkingService.getParkingSession(LOT_ID, 2L);

        mockMvc.perform(post(ADMIN_SESSION_PATH + "/reallocate").header("Authorization", ADMIN_AUTH))
            .andExpect(status().isOk())
            .andExpect(header().string("Cache-Control", "no-store"))
            .andExpect(jsonPath("$.space_id").value(3))
            .andExpect(jsonPath("$.floor_number").value(1))
            .andExpect(jsonPath("$.space_number").value(3))
            .andExpect(jsonPath("$.current_state").value("OCCUPIED"));

        ParkingSessionSnapshot moved = new ParkingSessionSnapshot(1L, PLATE_A,
            original.entryTime(), null, null, 1, 3);
        assertEquals(moved, parkingService.getParkingSession(LOT_ID, 1L));
        assertEquals(List.of(moved), parkingService.getParkingHistory(LOT_ID, PLATE_A));
        assertEquals(other, parkingService.getParkingSession(LOT_ID, 2L));
        assertEquals(3L, count("SELECT space_id FROM parking_session WHERE lot_id = 1 AND session_id = 1"));
        assertEquals(3L, count("SELECT active_space_id FROM parking_session WHERE lot_id = 1 AND session_id = 1"));
        List<ParkingSpaceSnapshot> spaces = parkingService.getFloorSpaces(LOT_ID, 1);
        assertEquals(new ParkingSpaceSnapshot(1, 1, 1, ParkingSpaceState.AVAILABLE), spaces.get(0));
        assertEquals(new ParkingSpaceSnapshot(2, 1, 2, ParkingSpaceState.OCCUPIED), spaces.get(1));
        assertEquals(new ParkingSpaceSnapshot(3, 1, 3, ParkingSpaceState.OCCUPIED), spaces.get(2));
        assertEquals(new SpaceSummary(45, 2, 43), parkingService.getSpaceSummary(LOT_ID));
        assertEquals(2L, sessionCount());
        assertEquals(3L, nextSessionId());

        // The released space becomes available for a later entry.
        assertEquals(new ParkingEntryResult(3L, 1, 1), parkingService.enterVehicle(LOT_ID, PLATE_C));
        parkingService.exitVehicle(LOT_ID, PLATE_A);
        assertEquals(Set.of(1, 2), parkingSessionRepo.findOccupiedSpaceIdsByFloor(LOT_ID, 1));
    }

    @Test
    void adminReallocatesAcrossFloorsAndUpdatesBothFloorSummaries() {
        for (int i = 0; i < 15; i++) {
            parkingService.enterVehicle(LOT_ID, plate(i));
        }
        ParkingSessionSnapshot original = parkingService.getParkingSession(LOT_ID, 1L);
        assertEquals(new ParkingSpaceSnapshot(16, 2, 1, ParkingSpaceState.OCCUPIED),
            parkingService.reassignParkingSpace(LOT_ID, 1L));
        assertEquals(new ParkingSessionSnapshot(1L, original.plateNumber(), original.entryTime(),
            null, null, 2, 1), parkingService.getParkingSession(LOT_ID, 1L));
        assertEquals(List.of(
            new FloorSummary(1, new SpaceSummary(15, 14, 1)),
            new FloorSummary(2, new SpaceSummary(15, 1, 14)),
            new FloorSummary(3, new SpaceSummary(15, 0, 15))
        ), parkingService.getFloorSummaries(LOT_ID));
        assertEquals(15L, sessionCount());
        assertEquals(16L, nextSessionId());
    }

    @Test
    void adminCannotReallocateCompletedSession() throws Exception {
        parkingService.enterVehicle(LOT_ID, PLATE_A);
        parkingService.exitVehicle(LOT_ID, PLATE_A);
        parkingService.enterVehicle(LOT_ID, PLATE_B);
        ParkingSessionSnapshot closed = parkingService.getParkingSession(LOT_ID, 1L);
        ParkingSessionSnapshot active = parkingService.getParkingSession(LOT_ID, 2L);

        mockMvc.perform(post(ADMIN_SESSION_PATH + "/reallocate").header("Authorization", ADMIN_AUTH))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.error_code").value("PARKING_SESSION_ALREADY_EXITED"));

        assertEquals(closed, parkingService.getParkingSession(LOT_ID, 1L));
        assertEquals(active, parkingService.getParkingSession(LOT_ID, 2L));
        assertEquals(new SpaceSummary(45, 1, 44), parkingService.getSpaceSummary(LOT_ID));
        assertEquals(3L, nextSessionId());
    }

    @Test
    void adminCannotReallocateWhenNoAlternativeSpaceExists() throws Exception {
        for (int i = 0; i < 45; i++) {
            parkingService.enterVehicle(LOT_ID, plate(i));
        }
        ParkingSessionSnapshot original = parkingService.getParkingSession(LOT_ID, 1L);

        mockMvc.perform(post(ADMIN_SESSION_PATH + "/reallocate").header("Authorization", ADMIN_AUTH))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.error_code").value("PARKING_LOT_FULL"));

        assertEquals(original, parkingService.getParkingSession(LOT_ID, 1L));
        assertEquals(new SpaceSummary(45, 45, 0), parkingService.getSpaceSummary(LOT_ID));
        assertEquals(45L, sessionCount());
        assertEquals(46L, nextSessionId());
        assertEquals(45L, count("SELECT COUNT(DISTINCT active_space_id) FROM parking_session WHERE lot_id = 1"));
    }

    // Hard delete

    @Test
    void adminDeletesActiveSessionAndReleasesSpaceWithoutReusingSessionId() throws Exception {
        parkingService.enterVehicle(LOT_ID, PLATE_A);

        mockMvc.perform(delete(ADMIN_SESSION_PATH).header("Authorization", ADMIN_AUTH))
            .andExpect(status().isNoContent())
            .andExpect(header().string("Cache-Control", "no-store"))
            .andExpect(content().string(""));
        assertEquals(0L, sessionCount());
        assertEquals(2L, nextSessionId());
        assertEquals(new SpaceSummary(45, 0, 45), parkingService.getSpaceSummary(LOT_ID));
        assertEquals(List.of(), parkingService.getParkingHistory(LOT_ID, PLATE_A));
        assertEquals(ParkingSpaceState.AVAILABLE, parkingService.getFloorSpaces(LOT_ID, 1).getFirst().currentState());

        mockMvc.perform(get(ADMIN_SESSION_PATH))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.error_code").value("PARKING_SESSION_NOT_FOUND"));
        mockMvc.perform(delete(ADMIN_SESSION_PATH).header("Authorization", ADMIN_AUTH))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.error_code").value("PARKING_SESSION_NOT_FOUND"));

        assertEquals(new ParkingEntryResult(2L, 1, 1), parkingService.enterVehicle(LOT_ID, PLATE_A));
        assertEquals(3L, nextSessionId());
        assertEquals(1L, sessionCount());
    }

    @Test
    void adminDeletesCompletedSessionWithoutReleasingSpaceOccupiedByAnotherVehicle() throws Exception {
        parkingService.enterVehicle(LOT_ID, PLATE_A);
        parkingService.exitVehicle(LOT_ID, PLATE_A);
        parkingService.enterVehicle(LOT_ID, PLATE_B);
        ParkingSessionSnapshot active = parkingService.getParkingSession(LOT_ID, 2L);

        mockMvc.perform(delete(ADMIN_SESSION_PATH).header("Authorization", ADMIN_AUTH))
            .andExpect(status().isNoContent());

        assertEquals(active, parkingService.getParkingSession(LOT_ID, 2L));
        assertEquals(List.of(), parkingService.getParkingHistory(LOT_ID, PLATE_A));
        assertEquals(List.of(active), parkingService.getParkingHistory(LOT_ID, PLATE_B));
        assertEquals(Set.of(1), parkingSessionRepo.findOccupiedSpaceIdsByFloor(LOT_ID, 1));
        assertEquals(new SpaceSummary(45, 1, 44), parkingService.getSpaceSummary(LOT_ID));
        assertEquals(1L, sessionCount());
        assertEquals(3L, nextSessionId());
        assertEquals(new ParkingEntryResult(3L, 1, 2), parkingService.enterVehicle(LOT_ID, PLATE_C));
    }

    // Authentication and nonexistent sessions

    @Test
    void adminMutationsRequireValidKeyAndLeaveDatabaseUnchanged() throws Exception {
        parkingService.enterVehicle(LOT_ID, PLATE_A);
        ParkingSessionSnapshot original = parkingService.getParkingSession(LOT_ID, 1L);

        for (String operation : List.of("plate", "reallocate", "delete")) {
            for (boolean missingKey : List.of(true, false)) {
                MockHttpServletRequestBuilder request = adminMutationRequest(operation, ADMIN_SESSION_PATH);
                if (!missingKey) {
                    request.header("Authorization", "Bearer wrong-key");
                }
                mockMvc.perform(request)
                    .andExpect(status().isUnauthorized())
                    .andExpect(header().string("WWW-Authenticate", "Bearer"))
                    .andExpect(header().string("Cache-Control", "no-store"))
                    .andExpect(jsonPath("$.error_code").value("ADMIN_KEY_INVALID"));
                assertEquals(original, parkingService.getParkingSession(LOT_ID, 1L));
                assertEquals(1L, sessionCount());
                assertEquals(2L, nextSessionId());
                assertEquals(new SpaceSummary(45, 1, 44), parkingService.getSpaceSummary(LOT_ID));
            }
        }
    }

    @Test
    void adminMutationsRejectUnknownSessionWithoutChangingExistingSession() throws Exception {
        parkingService.enterVehicle(LOT_ID, PLATE_A);
        ParkingSessionSnapshot original = parkingService.getParkingSession(LOT_ID, 1L);

        for (String operation : List.of("plate", "reallocate", "delete")) {
            mockMvc.perform(adminMutationRequest(operation, "/lots/1/parking_sessions/999")
                    .header("Authorization", ADMIN_AUTH))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error_code").value("PARKING_SESSION_NOT_FOUND"));
            assertEquals(original, parkingService.getParkingSession(LOT_ID, 1L));
        }
        assertEquals(1L, sessionCount());
        assertEquals(2L, nextSessionId());
        assertEquals(new SpaceSummary(45, 1, 44), parkingService.getSpaceSummary(LOT_ID));
    }

    // Rollback after actual SQL has been flushed, not just an in-memory mutation.

    @Test
    void rollsBackAdminPlateCorrectionAndGeneratedActivePlate() {
        parkingService.enterVehicle(LOT_ID, PLATE_A);
        ParkingSessionSnapshot original = parkingService.getParkingSession(LOT_ID, 1L);
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        IllegalStateException forcedFailure = new IllegalStateException("Forced plate correction failure");

        IllegalStateException actual = assertThrows(IllegalStateException.class,
            () -> tx.executeWithoutResult(status -> {
                parkingService.updatePlateNumber(LOT_ID, 1L, PLATE_B);
                entityManager.flush();
                assertEquals(PLATE_B, jdbcTemplate.queryForObject("""
                    SELECT active_plate_number FROM parking_session WHERE lot_id = 1 AND session_id = 1
                    """, String.class));
                throw forcedFailure;
            }));
        assertSame(forcedFailure, actual);
        assertEquals(original, parkingService.getParkingSession(LOT_ID, 1L));
        assertEquals(PLATE_A, jdbcTemplate.queryForObject("""
            SELECT active_plate_number FROM parking_session WHERE lot_id = 1 AND session_id = 1
            """, String.class));
        assertEquals(List.of(), parkingService.getParkingHistory(LOT_ID, PLATE_B));
        assertEquals(1L, sessionCount());
        assertEquals(2L, nextSessionId());
        assertEquals(new ParkingEntryResult(2L, 1, 2), parkingService.enterVehicle(LOT_ID, PLATE_B));
    }

    @Test
    void rollsBackAdminReallocationAndPreservesOriginalSpace() {
        parkingService.enterVehicle(LOT_ID, PLATE_A);
        ParkingSessionSnapshot original = parkingService.getParkingSession(LOT_ID, 1L);
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        IllegalStateException forcedFailure = new IllegalStateException("Forced reallocation failure");

        IllegalStateException actual = assertThrows(IllegalStateException.class,
            () -> tx.executeWithoutResult(status -> {
                assertEquals(new ParkingSpaceSnapshot(2, 1, 2, ParkingSpaceState.OCCUPIED),
                    parkingService.reassignParkingSpace(LOT_ID, 1L));
                entityManager.flush();
                assertEquals(2L, count("SELECT space_id FROM parking_session WHERE lot_id = 1 AND session_id = 1"));
                assertEquals(2L, count("SELECT active_space_id FROM parking_session WHERE lot_id = 1 AND session_id = 1"));
                // A lookup in the same persistence context must see the updated association.
                assertEquals(2, parkingService.getParkingSession(LOT_ID, 1L).spaceNumber());
                throw forcedFailure;
            }));
        assertSame(forcedFailure, actual);
        assertEquals(original, parkingService.getParkingSession(LOT_ID, 1L));
        assertEquals(Set.of(1), parkingSessionRepo.findOccupiedSpaceIdsByFloor(LOT_ID, 1));
        assertEquals(new SpaceSummary(45, 1, 44), parkingService.getSpaceSummary(LOT_ID));
        assertEquals(1L, sessionCount());
        assertEquals(2L, nextSessionId());
        assertEquals(new ParkingEntryResult(2L, 1, 2), parkingService.enterVehicle(LOT_ID, PLATE_B));
    }

    @Test
    void rollsBackAdminHardDeleteAndRestoresActiveSession() {
        parkingService.enterVehicle(LOT_ID, PLATE_A);
        ParkingSessionSnapshot original = parkingService.getParkingSession(LOT_ID, 1L);
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        IllegalStateException forcedFailure = new IllegalStateException("Forced delete failure");

        IllegalStateException actual = assertThrows(IllegalStateException.class,
            () -> tx.executeWithoutResult(status -> {
                parkingService.deleteParkingSession(LOT_ID, 1L);
                entityManager.flush();
                assertEquals(0L, sessionCount());
                throw forcedFailure;
            }));
        assertSame(forcedFailure, actual);
        assertEquals(original, parkingService.getParkingSession(LOT_ID, 1L));
        assertEquals(Set.of(1), parkingSessionRepo.findOccupiedSpaceIdsByFloor(LOT_ID, 1));
        assertEquals(new SpaceSummary(45, 1, 44), parkingService.getSpaceSummary(LOT_ID));
        assertEquals(1L, sessionCount());
        assertEquals(2L, nextSessionId());
        assertEquals(new ParkingEntryResult(2L, 1, 2), parkingService.enterVehicle(LOT_ID, PLATE_B));
    }

    // Concurrent administrator operations and normal vehicle operations.

    @Test
    void concurrentPlateCorrectionAndEntryCannotClaimSameActivePlate() throws Exception {
        parkingService.enterVehicle(LOT_ID, PLATE_A);
        List<String> results = concurrently(List.of(
            () -> attemptMutation(() -> parkingService.updatePlateNumber(LOT_ID, 1L, PLATE_B)),
            () -> attemptMutation(() -> parkingService.enterVehicle(LOT_ID, PLATE_B))
        ));
        assertEquals(1L, results.stream().filter("SUCCESS"::equals).count());
        assertEquals(1L, results.stream().filter(ParkingFailure.VEHICLE_ALREADY_PARKED.name()::equals).count());
        assertEquals(1, parkingService.getParkingHistory(LOT_ID, PLATE_B).size());
        assertEquals(PLATE_B, parkingService.getParkingHistory(LOT_ID, PLATE_B).getFirst().plateNumber());
        assertNull(parkingService.getParkingHistory(LOT_ID, PLATE_B).getFirst().exitTime());
        assertEquals(1L, jdbcTemplate.queryForObject("""
            SELECT COUNT(*) FROM parking_session WHERE lot_id = 1 AND active_plate_number = ?
            """, Long.class, PLATE_B));

        if ("SUCCESS".equals(results.get(0))) {
            assertEquals(PLATE_B, parkingService.getParkingSession(LOT_ID, 1L).plateNumber());
            assertEquals(1L, sessionCount());
            assertEquals(2L, nextSessionId());
            assertEquals(new SpaceSummary(45, 1, 44), parkingService.getSpaceSummary(LOT_ID));
        } else {
            assertEquals(PLATE_A, parkingService.getParkingSession(LOT_ID, 1L).plateNumber());
            assertEquals(PLATE_B, parkingService.getParkingSession(LOT_ID, 2L).plateNumber());
            assertEquals(2L, sessionCount());
            assertEquals(3L, nextSessionId());
            assertEquals(new SpaceSummary(45, 2, 43), parkingService.getSpaceSummary(LOT_ID));
        }
    }

    @Test
    void concurrentReallocationAndEntryPreserveUniqueAssignmentsAtCapacity() throws Exception {
        for (int i = 0; i < 44; i++) {
            parkingService.enterVehicle(LOT_ID, plate(i));
        }
        List<String> results = concurrently(List.of(
            () -> attemptMutation(() -> parkingService.reassignParkingSpace(LOT_ID, 1L)),
            () -> attemptMutation(() -> parkingService.enterVehicle(LOT_ID, PLATE_A))
        ));
        assertEquals("SUCCESS", results.get(1));
        ParkingSessionSnapshot moved = parkingService.getParkingSession(LOT_ID, 1L);
        ParkingSessionSnapshot entered = parkingService.getParkingSession(LOT_ID, 45L);

        if ("SUCCESS".equals(results.get(0))) {
            assertEquals(3, moved.floorNumber());
            assertEquals(15, moved.spaceNumber());
            assertEquals(1, entered.floorNumber());
            assertEquals(1, entered.spaceNumber());
        } else {
            assertEquals(ParkingFailure.LOT_FULL.name(), results.get(0));
            assertEquals(1, moved.floorNumber());
            assertEquals(1, moved.spaceNumber());
            assertEquals(3, entered.floorNumber());
            assertEquals(15, entered.spaceNumber());
        }
        assertEquals(plate(0), moved.plateNumber());
        assertEquals(PLATE_A, entered.plateNumber());
        assertEquals(new SpaceSummary(45, 45, 0), parkingService.getSpaceSummary(LOT_ID));
        assertEquals(45L, sessionCount());
        assertEquals(46L, nextSessionId());
        assertEquals(45L, count("SELECT COUNT(DISTINCT active_space_id) FROM parking_session WHERE lot_id = 1"));
    }

    @Test
    void concurrentHardDeleteAndExitLeaveNoSessionOrOccupiedSpace() throws Exception {
        parkingService.enterVehicle(LOT_ID, PLATE_A);
        List<String> results = concurrently(List.of(
            () -> attemptMutation(() -> parkingService.deleteParkingSession(LOT_ID, 1L)),
            () -> attemptMutation(() -> parkingService.exitVehicle(LOT_ID, PLATE_A))
        ));
        assertEquals("SUCCESS", results.get(0));
        assertTrue(Set.of("SUCCESS", ParkingFailure.SESSION_NOT_FOUND.name()).contains(results.get(1)));
        assertEquals(0L, sessionCount());
        assertEquals(2L, nextSessionId());
        assertEquals(List.of(), parkingService.getParkingHistory(LOT_ID, PLATE_A));
        assertEquals(new SpaceSummary(45, 0, 45), parkingService.getSpaceSummary(LOT_ID));
        assertEquals(new ParkingEntryResult(2L, 1, 1), parkingService.enterVehicle(LOT_ID, PLATE_A));
    }

    @Test
    void hardDeleteHonorsLotLockTimeoutAndCanBeRetriedAfterLockRelease() throws Exception {
        parkingService.enterVehicle(LOT_ID, PLATE_A);
        ParkingSessionSnapshot original = parkingService.getParkingSession(LOT_ID, 1L);
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        ExecutorService pool = Executors.newSingleThreadExecutor();

        try {
            tx.executeWithoutResult(status -> {
                assertEquals(LOT_ID, jdbcTemplate.queryForObject("""
                    SELECT lot_id FROM parking_lot WHERE lot_id = 1 FOR UPDATE
                    """, Integer.class));

                Future<?> request = pool.submit(() -> {
                    mockMvc.perform(delete(ADMIN_SESSION_PATH).header("Authorization", ADMIN_AUTH))
                        .andExpect(status().isServiceUnavailable())
                        .andExpect(jsonPath("$.error_code").value("PARKING_LOT_BUSY"));
                    return null;
                });
                assertDoesNotThrow(() -> request.get(15, TimeUnit.SECONDS));
            });
        } finally {
            pool.shutdownNow();
            assertTrue(pool.awaitTermination(30, TimeUnit.SECONDS));
        }

        assertEquals(original, parkingService.getParkingSession(LOT_ID, 1L));
        assertEquals(1L, sessionCount());
        assertEquals(2L, nextSessionId());
        assertEquals(new SpaceSummary(45, 1, 44), parkingService.getSpaceSummary(LOT_ID));

        // Explicit retry after confirming the session still exists and the lock is released.
        mockMvc.perform(delete(ADMIN_SESSION_PATH).header("Authorization", ADMIN_AUTH))
            .andExpect(status().isNoContent());
        assertEquals(0L, sessionCount());
        assertEquals(2L, nextSessionId());
        assertEquals(new SpaceSummary(45, 0, 45), parkingService.getSpaceSummary(LOT_ID));
    }

    @Test
    void allocatesAllSpacesInFloorAndSpacePriorityOrder() {
        int floors = 3;
        int spacesPerFloor = 15;
        int totalSpaces = floors * spacesPerFloor;

        for (int i = 0; i < totalSpaces; i++) {
            int expectedFloor = i / spacesPerFloor + 1;
            int expectedSpace = i % spacesPerFloor + 1;
            long expectedSessionId = i + 1L;

            ParkingEntryResult result =
                parkingService.enterVehicle(LOT_ID, plate(i));

            assertEquals(
                new ParkingEntryResult(
                    expectedSessionId,
                    expectedFloor,
                    expectedSpace
                ),
                result,
                "Unexpected allocation at entry " + expectedSessionId
            );

            assertEquals(
                new SpaceSummary(
                    totalSpaces,
                    i + 1,
                    totalSpaces - i - 1
                ),
                parkingService.getSpaceSummary(LOT_ID)
            );
        }

        assertEquals(List.of(
            new FloorSummary(1, new SpaceSummary(15, 15, 0)),
            new FloorSummary(2, new SpaceSummary(15, 15, 0)),
            new FloorSummary(3, new SpaceSummary(15, 15, 0))
        ), parkingService.getFloorSummaries(LOT_ID));

        assertEquals(45L, sessionCount());
        assertEquals(46L, nextSessionId());

        assertEquals(45L, count(
            "SELECT COUNT(DISTINCT active_space_id) " +
            "FROM parking_session WHERE lot_id = 1"
        ));

        assertFailure(
            ParkingFailure.LOT_FULL,
            () -> parkingService.enterVehicle(LOT_ID, PLATE_B)
        );

        assertEquals(45L, sessionCount());
        assertEquals(46L, nextSessionId());

        assertEquals(
            new SpaceSummary(45, 45, 0),
            parkingService.getSpaceSummary(LOT_ID)
        );
    }
}
