package com.comparehub.service.impl;

import com.comparehub.dto.AuthResponseDto;
import com.comparehub.dto.AuthUserDto;
import com.comparehub.dto.LoginRequestDto;
import com.comparehub.dto.RegisterRequestDto;
import com.comparehub.exception.DuplicateResourceException;
import com.comparehub.model.User;
import com.comparehub.repository.UserRepository;
import com.comparehub.security.JwtTokenProvider;
import com.comparehub.security.UserPrincipal;
import com.comparehub.service.AuthService;
import com.comparehub.service.EmailVerificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuthServiceImpl implements AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final JwtTokenProvider tokenProvider;

    private EmailVerificationService emailVerificationService;

    @Autowired(required = false)
    public void setEmailVerificationService(EmailVerificationService emailVerificationService) {
        this.emailVerificationService = emailVerificationService;
    }

    @Override
    @Transactional
    public AuthResponseDto register(RegisterRequestDto request) {
        String normalizedEmail = request.getEmail().trim().toLowerCase();

        if (userRepository.existsByEmail(normalizedEmail)) {
            throw new DuplicateResourceException("User already exists with email: " + normalizedEmail);
        }

        User user = User.builder()
                .name(request.getName().trim())
                .email(normalizedEmail)
                .passwordHash(passwordEncoder.encode(request.getPassword()))
                .emailVerified(false)
                .emailAlertsConsent(false)
                .pushAlertsConsent(false)
                .build();

        User savedUser = userRepository.save(user);

        if (emailVerificationService != null && savedUser.getId() != null) {
            try {
                emailVerificationService.requestVerificationForUser(savedUser.getId());
            } catch (Exception ex) {
                log.warn("Post-registration email verification dispatch failed for user {}: {}",
                        savedUser.getId(), ex.getMessage());
            }
        }

        String token = tokenProvider.generateTokenFromUserIdAndEmail(
                savedUser.getId(), savedUser.getEmail(), savedUser.getName());

        return AuthResponseDto.builder()
                .token(token)
                .user(toDto(savedUser))
                .build();
    }

    @Override
    public AuthResponseDto login(LoginRequestDto request) {
        String normalizedEmail = request.getEmail().trim().toLowerCase();

        Authentication authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(normalizedEmail, request.getPassword()));

        SecurityContextHolder.getContext().setAuthentication(authentication);

        UserPrincipal userPrincipal = (UserPrincipal) authentication.getPrincipal();
        String token = tokenProvider.generateToken(authentication);

        AuthUserDto userDto = userPrincipal.getId() != null
                ? userRepository.findById(userPrincipal.getId()).map(this::toDto).orElseGet(() -> toDto(userPrincipal))
                : toDto(userPrincipal);

        return AuthResponseDto.builder()
                .token(token)
                .user(userDto)
                .build();
    }

    @Override
    public AuthUserDto getCurrentUser(UserPrincipal currentUser) {
        if (currentUser.getId() != null) {
            return userRepository.findById(currentUser.getId())
                    .map(this::toDto)
                    .orElseGet(() -> toDto(currentUser));
        }
        return toDto(currentUser);
    }

    private AuthUserDto toDto(User user) {
        return AuthUserDto.builder()
                .id(user.getId())
                .name(user.getName())
                .email(user.getEmail())
                .emailVerified(Boolean.TRUE.equals(user.getEmailVerified()))
                .emailVerifiedAt(user.getEmailVerifiedAt())
                .emailAlertsConsent(Boolean.TRUE.equals(user.getEmailAlertsConsent()))
                .pushAlertsConsent(Boolean.TRUE.equals(user.getPushAlertsConsent()))
                .build();
    }

    private AuthUserDto toDto(UserPrincipal principal) {
        return AuthUserDto.builder()
                .id(principal.getId())
                .name(principal.getName())
                .email(principal.getEmail())
                .build();
    }
}
