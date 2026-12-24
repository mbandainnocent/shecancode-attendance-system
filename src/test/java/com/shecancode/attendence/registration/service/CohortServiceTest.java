package com.shecancode.attendence.registration.service;

import com.shecancode.attendence.registration.dao.CohortRequestDao;
import com.shecancode.attendence.registration.dao.CohortResponseDao;
import com.shecancode.attendence.registration.Exception.CohortAlreadyExistException;
import com.shecancode.attendence.registration.Exception.ProgramNotFoundException;
import com.shecancode.attendence.registration.Model.Cohort;
import com.shecancode.attendence.registration.Model.Program;
import com.shecancode.attendence.registration.Repository.CohortRepository;
import com.shecancode.attendence.registration.Repository.ProgramRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CohortServiceTest {

    @Mock
    private CohortRepository cohortRepository;

    @Mock
    private ProgramRepository programRepository;

    @Mock
    private com.shecancode.attendence.registration.Repository.StudentRepository studentRepository;

    @Mock
    private StudentSyncPublisher syncPublisher;

    @Mock
    private com.shecancode.attendence.Attendence.Repo.AttendanceSessionRepository sessionRepository;

    @Mock
    private com.shecancode.attendence.Attendence.Repo.AttendanceAlertRepository alertRepository;

    @InjectMocks
    private CohortService cohortService;

    private CohortRequestDao cohortRequestToTest;
    private final UUID programId = UUID.randomUUID();
    private Program program;

    @BeforeEach
    void SetUp(){

        program = Program.builder().id(programId).programName("Backend").build();

        cohortRequestToTest = CohortRequestDao.builder()
                .cohortNumber("C10")
                .programId(programId)
                .startDate(LocalDate.now())
                .endDate(LocalDate.now())
                .stipendEligible(true)
                .stipendAmount(new BigDecimal("50000.00"))
                .build();

    }

    @Test
    void givenNewCohortNumber_whenCreateCohort_thenCohortIsSaved(){

        when(programRepository.findByIdAndDeletedAtIsNull(programId)).thenReturn(Optional.of(program));
        when(cohortRepository.existsByProgram_IdAndCohortNumber(programId, "C10")).thenReturn(false);
        when(cohortRepository.save(any(Cohort.class))).thenAnswer(invocation -> invocation.getArgument(0));

        CohortResponseDao savedCohort = cohortService.createCohort(cohortRequestToTest);

        assertNotNull(savedCohort);
        assertEquals("C10", savedCohort.getCohortNumber());
        assertEquals("Backend", savedCohort.getProgramName());
        assertTrue(savedCohort.isStipendEligible());
        assertEquals(new BigDecimal("50000.00"), savedCohort.getStipendAmount());
        verify(cohortRepository).existsByProgram_IdAndCohortNumber(programId, "C10");
        verify(cohortRepository, times(1)).save(any(Cohort.class));
    }

    @Test
    void test_createCohort_AlreadyExists_ThrowsException(){
        when(programRepository.findByIdAndDeletedAtIsNull(programId)).thenReturn(Optional.of(program));
        when(cohortRepository.existsByProgram_IdAndCohortNumber(programId, "C10")).thenReturn(true);

        assertThrows(CohortAlreadyExistException.class, () -> cohortService.createCohort(cohortRequestToTest));
    }

    @Test
    void test_createCohort_InvalidProgram_ThrowsNotFound(){
        when(programRepository.findByIdAndDeletedAtIsNull(programId)).thenReturn(Optional.empty());

        assertThrows(ProgramNotFoundException.class, () -> cohortService.createCohort(cohortRequestToTest));
        verify(cohortRepository, never()).save(any(Cohort.class));
    }

    @Test
    void givenNoStipendDecision_whenCreateCohort_thenRejected(){
        cohortRequestToTest.setStipendEligible(null);
        when(programRepository.findByIdAndDeletedAtIsNull(programId)).thenReturn(Optional.of(program));
        when(cohortRepository.existsByProgram_IdAndCohortNumber(programId, "C10")).thenReturn(false);

        assertThrows(IllegalArgumentException.class, () -> cohortService.createCohort(cohortRequestToTest));
        verify(cohortRepository, never()).save(any(Cohort.class));
    }



    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.NullSource
    @org.junit.jupiter.params.provider.ValueSource(strings = {"0", "-10", "1.001", "100000000000000000"})
    void eligibleCohortRejectsInvalidAmount(String amount) {
        cohortRequestToTest.setStipendAmount(amount == null ? null : new BigDecimal(amount));
        when(programRepository.findByIdAndDeletedAtIsNull(programId)).thenReturn(Optional.of(program));
        assertThrows(IllegalArgumentException.class, () -> cohortService.createCohort(cohortRequestToTest));
        verify(cohortRepository, never()).save(any());
    }

    @Test
    void ineligibleCohortNeedsNoAmount() {
        cohortRequestToTest.setStipendEligible(false);
        cohortRequestToTest.setStipendAmount(null);
        when(programRepository.findByIdAndDeletedAtIsNull(programId)).thenReturn(Optional.of(program));
        when(cohortRepository.save(any(Cohort.class))).thenAnswer(i -> i.getArgument(0));
        assertNull(cohortService.createCohort(cohortRequestToTest).getStipendAmount());
    }

    @Test
    void updatePreservesAmountAndDisablingEligibilityClearsIt() {
        UUID id = UUID.randomUUID();
        Cohort cohort = Cohort.builder().id(id).program(program).stipendEligible(true)
                .stipendAmount(new BigDecimal("50000.00")).build();
        when(cohortRepository.findByIdAndDeletedAtIsNull(id)).thenReturn(Optional.of(cohort));
        when(cohortRepository.save(any(Cohort.class))).thenAnswer(i -> i.getArgument(0));
        cohortRequestToTest.setStipendEligible(null);
        cohortRequestToTest.setStipendAmount(null);
        assertEquals(new BigDecimal("50000.00"), cohortService.updateCohort(id, cohortRequestToTest).getStipendAmount());
        cohortRequestToTest.setStipendAmount(new BigDecimal("60000.00"));
        assertEquals(new BigDecimal("60000.00"), cohortService.updateCohort(id, cohortRequestToTest).getStipendAmount());
        cohortRequestToTest.setStipendEligible(false);
        cohortRequestToTest.setStipendAmount(null);
        assertNull(cohortService.updateCohort(id, cohortRequestToTest).getStipendAmount());
        cohortRequestToTest.setStipendEligible(true);
        assertThrows(IllegalArgumentException.class, () -> cohortService.updateCohort(id, cohortRequestToTest));
    }

    @Test
    void cohortDatesMustLieWithinTheProgramsDates() {
        program.setProgramStartDate(LocalDate.of(2026, 1, 1));
        program.setProgramEndDate(LocalDate.of(2026, 6, 30));
        cohortRequestToTest.setStartDate(LocalDate.of(2025, 12, 1));
        cohortRequestToTest.setEndDate(LocalDate.of(2026, 7, 31));
        when(programRepository.findByIdAndDeletedAtIsNull(programId)).thenReturn(Optional.of(program));

        var error = assertThrows(com.shecancode.attendence.registration.Exception.FieldValidationException.class,
                () -> cohortService.createCohort(cohortRequestToTest));

        assertEquals(java.util.List.of("startDate", "endDate"),
                error.getFieldErrors().stream().map(e -> e.field()).toList());
        verify(cohortRepository, never()).save(any());
    }

    @Test
    void endBeforeStartIsAFieldError() {
        cohortRequestToTest.setStartDate(LocalDate.of(2026, 3, 1));
        cohortRequestToTest.setEndDate(LocalDate.of(2026, 2, 1));
        when(programRepository.findByIdAndDeletedAtIsNull(programId)).thenReturn(Optional.of(program));

        var error = assertThrows(com.shecancode.attendence.registration.Exception.FieldValidationException.class,
                () -> cohortService.createCohort(cohortRequestToTest));

        assertEquals("endDate", error.getFieldErrors().get(0).field());
    }

    @Test
    void aCohortWithAttendanceCannotMoveToAnotherProgram() {
        UUID id = UUID.randomUUID();
        Program other = Program.builder().id(UUID.randomUUID()).programName("Frontend").build();
        Cohort cohort = Cohort.builder().id(id).cohortNumber("C10").program(program).stipendEligible(false)
                .startDate(LocalDate.of(2026, 3, 1)).endDate(LocalDate.of(2026, 5, 1)).build();
        when(cohortRepository.findByIdAndDeletedAtIsNull(id)).thenReturn(Optional.of(cohort));
        when(programRepository.findByIdAndDeletedAtIsNull(other.getId())).thenReturn(Optional.of(other));
        when(sessionRepository.existsByCohort_Id(id)).thenReturn(true);
        cohortRequestToTest.setProgramId(other.getId());

        assertThrows(com.shecancode.attendence.registration.Exception.ResourceInUseException.class,
                () -> cohortService.updateCohort(id, cohortRequestToTest));
        assertEquals(program, cohort.getProgram());
    }

    @Test
    void aCohortWithoutAttendanceMovesWithItsStudents() {
        UUID id = UUID.randomUUID();
        Program other = Program.builder().id(UUID.randomUUID()).programName("Frontend").build();
        Cohort cohort = Cohort.builder().id(id).cohortNumber("C10").program(program).stipendEligible(true)
                .stipendAmount(new BigDecimal("50000.00"))
                .startDate(LocalDate.of(2026, 3, 1)).endDate(LocalDate.of(2026, 5, 1)).build();
        var student = com.shecancode.attendence.registration.Model.Student.builder()
                .id(UUID.randomUUID()).cohort(cohort).program(program).build();
        when(cohortRepository.findByIdAndDeletedAtIsNull(id)).thenReturn(Optional.of(cohort));
        when(programRepository.findByIdAndDeletedAtIsNull(other.getId())).thenReturn(Optional.of(other));
        when(sessionRepository.existsByCohort_Id(id)).thenReturn(false);
        when(studentRepository.findByCohort_IdAndDeletedAtIsNullOrderByStudentFirstNameAscStudentLastNameAsc(id))
                .thenReturn(java.util.List.of(student));
        when(cohortRepository.save(any(Cohort.class))).thenAnswer(i -> i.getArgument(0));
        cohortRequestToTest.setProgramId(other.getId());

        CohortResponseDao moved = cohortService.updateCohort(id, cohortRequestToTest);

        assertEquals(other.getId(), moved.getProgramId());
        assertEquals(other, student.getProgram());
        verify(syncPublisher).studentsChanged(java.util.List.of(student));
    }
}
