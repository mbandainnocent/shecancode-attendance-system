package com.shecancode.attendence.auth.service;

import com.shecancode.attendence.auth.dto.FinanceInviteRequest;
import com.shecancode.attendence.auth.dto.InvitedAccountResponse;
import com.shecancode.attendence.auth.model.AccountStatus;
import com.shecancode.attendence.auth.model.AppUser;
import com.shecancode.attendence.auth.model.Role;
import com.shecancode.attendence.auth.repository.UserRepository;
import com.shecancode.attendence.auth.util.EmailUtils;
import com.shecancode.attendence.registration.Exception.EmailAlreadyExistException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Admin-driven creation of FINANCE accounts, using the same invitation/activation
 * flow as trainers: no password is set here — the user sets one on activation.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FinanceUserService {

    private final UserRepository userRepository;
    private final ActivationService activationService;

    @Transactional
    public InvitedAccountResponse inviteFinanceUser(FinanceInviteRequest request) {
        String email = EmailUtils.normalize(request.getEmail());

        if (userRepository.existsByUsername(email)) {
            throw new EmailAlreadyExistException("A user with this email already exists.");
        }

        AppUser financeUser = AppUser.builder()
                .username(email)
                .password(null)
                .fullName(request.getFullName())
                .role(Role.FINANCE)
                .enabled(false)
                .accountStatus(AccountStatus.INVITED)
                .build();
        userRepository.save(financeUser);

        boolean emailSent = activationService.sendFinanceInvitation(financeUser);
        log.info("Finance user invited (pending activation): [{}]", email);

        return InvitedAccountResponse.builder()
                .userId(financeUser.getId())
                .email(financeUser.getUsername())
                .fullName(financeUser.getFullName())
                .role(financeUser.getRole())
                .accountStatus(financeUser.getAccountStatus())
                .invitationEmailSent(emailSent)
                .build();
    }
}
