package com.shecancode.attendence.auth.security;

import com.shecancode.attendence.Attendence.Controller.AttendanceController;
import com.shecancode.attendence.Attendence.Service.AttendanceService;
import com.shecancode.attendence.Attendence.Service.StudentDailyStipendService;
import com.shecancode.attendence.auth.controller.FinanceUserController;
import com.shecancode.attendence.auth.controller.TrainerController;
import com.shecancode.attendence.auth.service.FinanceUserService;
import com.shecancode.attendence.auth.service.TrainerService;
import com.shecancode.attendence.registration.controller.CohortController;
import com.shecancode.attendence.registration.controller.ProgramController;
import com.shecancode.attendence.registration.controller.StudentController;
import com.shecancode.attendence.registration.controller.StudentLifeCycleController;
import com.shecancode.attendence.registration.dao.StudentResponseDao;
import com.shecancode.attendence.registration.service.CohortService;
import com.shecancode.attendence.registration.service.ProgramService;
import com.shecancode.attendence.registration.service.StudentLifeCycleService;
import com.shecancode.attendence.registration.service.StudentRegistrationService;
import com.shecancode.attendence.registration.service.TrainerCohortAssignmentService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * TRAINER adds students to cohorts an admin has set up, and browses programs and cohorts to
 * get there; it cannot set up programs/cohorts, change a student's lifecycle or invite staff.
 */
@WebMvcTest(controllers = {
        AttendanceController.class, StudentController.class, StudentLifeCycleController.class,
        CohortController.class, ProgramController.class, TrainerController.class, FinanceUserController.class
})
@Import({SecurityConfig.class, AuthEntryPoint.class, AccessDeniedHandlerImpl.class})
class TrainerRoleAccessTest {

    private static final UUID PROGRAM = UUID.randomUUID();
    private static final UUID COHORT = UUID.randomUUID();
    private static final UUID STUDENT = UUID.randomUUID();
    private static final String NEW_STUDENT = "{\"email\":\"aline@example.com\",\"programId\":\"" + PROGRAM
            + "\",\"cohortId\":\"" + COHORT + "\"}";

    @Autowired
    private MockMvc mockMvc;

    @MockBean private JwtService jwtService;
    @MockBean private UserDetailsService userDetailsService;
    @MockBean private AttendanceService attendanceService;
    @MockBean private com.shecancode.attendence.Attendence.Service.UnmarkedAttendanceService unmarkedAttendanceService;
    @MockBean private StudentRegistrationService studentRegistrationService;
    @MockBean private StudentLifeCycleService studentLifeCycleService;
    @MockBean private CohortService cohortService;
    @MockBean private ProgramService programService;
    @MockBean private TrainerService trainerService;
    @MockBean private FinanceUserService financeUserService;
    @MockBean private StudentDailyStipendService studentDailyStipendService;
    @MockBean private com.shecancode.attendence.registration.service.TermsService termsService;
    @MockBean private TrainerCohortAssignmentService trainerCohortAssignmentService;

    @Test
    @WithMockUser(roles = "TRAINER")
    void trainerCanAddAStudent() throws Exception {
        StudentResponseDao created = org.mockito.Mockito.mock(StudentResponseDao.class);
        when(created.getStudentId()).thenReturn(STUDENT);
        when(studentRegistrationService.createStudentAccount(any())).thenReturn(created);

        mockMvc.perform(post("/api/v1/students").contentType(MediaType.APPLICATION_JSON).content(NEW_STUDENT))
                .andExpect(status().isCreated());
    }

    @Test
    @WithMockUser(roles = "TRAINER")
    void trainerCanBrowseProgramsAndCohorts() throws Exception {
        for (RequestBuilder request : new RequestBuilder[]{
                get("/api/v1/programs"),
                get("/api/v1/programs/" + PROGRAM),
                get("/api/v1/cohort"),
                get("/api/v1/cohort/" + COHORT),
        }) {
            int status = mockMvc.perform(request).andReturn().getResponse().getStatus();
            assertThat(status).as("TRAINER should be allowed: %s", describe(request)).isNotIn(401, 403);
        }
    }

    @Test
    @WithMockUser(roles = "TRAINER")
    void trainerCannotSetUpProgramsCohortsOrChangeStudentLifecycle() throws Exception {
        String json = "{}";
        for (RequestBuilder request : new RequestBuilder[]{
                post("/api/v1/programs").contentType(MediaType.APPLICATION_JSON).content(json),
                put("/api/v1/programs/" + PROGRAM).contentType(MediaType.APPLICATION_JSON).content(json),
                delete("/api/v1/programs/" + PROGRAM),
                post("/api/v1/cohort").contentType(MediaType.APPLICATION_JSON).content(json),
                put("/api/v1/cohort/" + COHORT).contentType(MediaType.APPLICATION_JSON).content(json),
                delete("/api/v1/cohort/" + COHORT),
                delete("/api/v1/students/" + STUDENT),
                patch("/api/v1/students/" + STUDENT + "/dropout"),
                post("/api/v1/trainers").contentType(MediaType.APPLICATION_JSON).content(json),
        }) {
            int status = mockMvc.perform(request).andReturn().getResponse().getStatus();
            assertThat(status).as("TRAINER should be refused: %s", describe(request)).isEqualTo(403);
        }
    }

    @Test
    @WithMockUser(roles = "FINANCE")
    void financeStillCannotAddStudents() throws Exception {
        mockMvc.perform(post("/api/v1/students").contentType(MediaType.APPLICATION_JSON).content(NEW_STUDENT))
                .andExpect(status().isForbidden());
    }

    private static String describe(RequestBuilder request) {
        var built = request.buildRequest(new org.springframework.mock.web.MockServletContext());
        return built.getMethod() + " " + built.getRequestURI();
    }
}
