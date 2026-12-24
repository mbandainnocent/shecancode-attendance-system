package com.shecancode.attendence.registration.security;

import com.shecancode.attendence.auth.model.AppUser;
import com.shecancode.attendence.auth.model.Role;
import com.shecancode.attendence.registration.service.TrainerCohortAssignmentService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

import java.util.Map;
import java.util.UUID;

/** Enforces trainer-to-cohort assignments on every route that carries a cohortId path variable. */
@Component
public class TrainerCohortAccessInterceptor implements HandlerInterceptor {
    private final TrainerCohortAssignmentService assignmentService;

    public TrainerCohortAccessInterceptor(TrainerCohortAssignmentService assignmentService) {
        this.assignmentService = assignmentService;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof AppUser user)
                || user.getRole() != Role.TRAINER) {
            return true;
        }
        Object variables = request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
        if (!(variables instanceof Map<?, ?> pathVariables) || !pathVariables.containsKey("cohortId")) {
            return true;
        }
        try {
            UUID cohortId = UUID.fromString(String.valueOf(pathVariables.get("cohortId")));
            if (assignmentService.hasAccess(user.getId(), cohortId)) return true;
        } catch (IllegalArgumentException ignored) {
            // Let normal request binding report malformed identifiers.
            return true;
        }
        response.sendError(HttpServletResponse.SC_FORBIDDEN, "Trainer is not assigned to this cohort");
        return false;
    }
}
