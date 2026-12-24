package com.shecancode.attendence.auth.security;

import com.shecancode.attendence.Attendence.Controller.AttendanceController;
import com.shecancode.attendence.Attendence.Controller.AttendanceRecordController;
import com.shecancode.attendence.Attendence.Controller.ProgramAttendanceController;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * FINANCE is read-only in this service: it can view programs, cohorts, students and
 * attendance, but cannot record attendance, add/change students or invite users.
 */
@WebMvcTest(controllers = {
        AttendanceController.class, AttendanceRecordController.class, ProgramAttendanceController.class,
        StudentController.class, StudentLifeCycleController.class, CohortController.class,
        ProgramController.class, TrainerController.class, FinanceUserController.class
})
@Import({SecurityConfig.class, AuthEntryPoint.class, AccessDeniedHandlerImpl.class})
class FinanceRoleAccessTest {

    private static final UUID PROGRAM = UUID.randomUUID();
    private static final UUID COHORT = UUID.randomUUID();
    private static final UUID STUDENT = UUID.randomUUID();
    private static final String COHORT_ATTENDANCE =
            "/api/v1/programs/" + PROGRAM + "/cohorts/" + COHORT + "/attendance";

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
    @MockBean private TrainerCohortAssignmentService trainerCohortAssignmentService;
    @MockBean private StudentDailyStipendService studentDailyStipendService;
    @MockBean private com.shecancode.attendence.registration.service.TermsService termsService;

    @Test
    @WithMockUser(roles = "FINANCE")
    void financeCanViewAttendanceStudentsCohortsAndPrograms() throws Exception {
        for (RequestBuilder request : new RequestBuilder[]{
                get(COHORT_ATTENDANCE),
                get(COHORT_ATTENDANCE + "/summary"),
                get(COHORT_ATTENDANCE + "/sessions/2026-11-20"),
                get(COHORT_ATTENDANCE + "/students/" + STUDENT),
                get("/api/v1/programs/" + PROGRAM + "/attendance"),
                get("/api/v1/attendance/alerts"),
                get("/api/v1/students"),
                get("/api/v1/students/" + STUDENT),
                get("/api/v1/cohort"),
                get("/api/v1/cohort/" + COHORT),
                get("/api/v1/cohort/" + COHORT + "/participants"),
                get("/api/v1/cohort/" + COHORT + "/progress"),
                get("/api/v1/programs"),
                get("/api/v1/programs/" + PROGRAM),
                get("/api/v1/programs/" + PROGRAM + "/participants"),
        }) {
            int status = mockMvc.perform(request).andReturn().getResponse().getStatus();
            assertThat(status)
                    .as("FINANCE should be allowed: %s", describe(request))
                    .isNotIn(401, 403);
        }
    }

    @Test
    @WithMockUser(roles = "FINANCE")
    void financeCannotRecordAttendanceOrManageStudentsOrUsers() throws Exception {
        String json = "{}";
        for (RequestBuilder request : new RequestBuilder[]{
                put(COHORT_ATTENDANCE + "/sessions/2026-11-20").contentType(MediaType.APPLICATION_JSON).content(json),
                put(COHORT_ATTENDANCE + "/sessions/2026-11-20/students/" + STUDENT)
                        .contentType(MediaType.APPLICATION_JSON).content(json),
                patch("/api/v1/attendance/" + UUID.randomUUID()).contentType(MediaType.APPLICATION_JSON).content(json),
                post("/api/v1/students").contentType(MediaType.APPLICATION_JSON).content(json),
                delete("/api/v1/students/" + STUDENT),
                patch("/api/v1/students/" + STUDENT + "/dropout"),
                post("/api/v1/programs").contentType(MediaType.APPLICATION_JSON).content(json),
                post("/api/v1/trainers").contentType(MediaType.APPLICATION_JSON).content(json),
                post("/api/v1/finance-users").contentType(MediaType.APPLICATION_JSON).content(json),
                patch("/api/v1/users/" + UUID.randomUUID()).contentType(MediaType.APPLICATION_JSON).content(json),
                post("/api/v1/students/me/terms").contentType(MediaType.APPLICATION_JSON).content(json),
                get("/api/v1/trainers/me/cohorts"),
                get("/api/v1/trainers/" + UUID.randomUUID() + "/cohorts"),
        }) {
            mockMvc.perform(request).andExpect(status().isForbidden());
        }
    }

    @Test
    @WithMockUser(roles = "TRAINER")
    void onlyAdminCanInviteFinanceUsers() throws Exception {
        mockMvc.perform(post("/api/v1/finance-users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"alice@example.com\",\"fullName\":\"Alice\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void adminCanInviteFinanceUser() throws Exception {
        mockMvc.perform(post("/api/v1/finance-users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"alice@example.com\",\"fullName\":\"Alice\"}"))
                .andExpect(status().isCreated());
    }

    private static String describe(RequestBuilder request) {
        var built = request.buildRequest(new org.springframework.mock.web.MockServletContext());
        return built.getMethod() + " " + built.getRequestURI();
    }
}
