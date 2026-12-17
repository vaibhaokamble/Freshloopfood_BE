package com.freshloop.auth.service;

import com.freshloop.auth.entity.AccountInvitation;
import com.freshloop.auth.entity.AppUser;
import com.freshloop.auth.repository.AccountInvitationRepository;
import com.freshloop.auth.repository.AppUserRepository;
import com.freshloop.auth.request.JoinAccountRequest;
import com.freshloop.settings.repository.StoreRepository;
import com.freshloop.supplier.repository.SupplierRepository;
import com.freshloop.shared.error.ApiException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AccountAccessService {
    private final AppUserRepository users;
    private final AccountInvitationRepository invitations;
    private final StoreRepository stores;
    private final SupplierRepository suppliers;
    private final CurrentActorService actors;
    private final PasswordEncoder encoder;
    private final EmailVerificationService verification;
    private final Clock clock;

    public record InvitationInfo(UUID id, String email, String role, UUID supplierId, Instant expiresAt, boolean used) {
        static InvitationInfo from(AccountInvitation value) {
            return new InvitationInfo(value.getId(), value.getEmail(), value.getRole(), value.getSupplierId(),
                    value.getExpiresAt(), value.isUsed());
        }
    }
    public record CreatedInvitation(InvitationInfo invitation, String token) {}
    public record JoinInfo(String storeName, String email, String role) {}
    public record Member(UUID id, String username, String email, String role, boolean active, boolean accessRevoked) {
        static Member from(AppUser user) {
            return new Member(user.getId(), user.getUsername(), user.getEmail(), user.getRole(), user.isActive(), user.isAccessRevoked());
        }
    }
    public record AccessPage<T>(List<T> items, int page, int totalPages) {}

    private AuthenticatedUser admin() {
        var actor = actors.authenticatedUser().orElseThrow(() -> forbidden());
        if (!"ADMIN".equals(actor.role())) throw forbidden();
        return actor;
    }

    @Transactional
    public CreatedInvitation invite(String email, String role, UUID supplierId) {
        var actor = admin();
        if (!Set.of("MANAGER", "CLERK", "SUPPLIER").contains(role))
            throw new ApiException(HttpStatus.BAD_REQUEST, "ROLE_INVALID", "Choose storekeeper, cashier or supplier.");
        if ("SUPPLIER".equals(role)) {
            requireSupplier(actor.storeId(), supplierId);
        } else if (supplierId != null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "SUPPLIER_INVALID", "Only supplier accounts can link to a supplier.");
        }
        var invitation = new AccountInvitation();
        invitation.setId(UUID.randomUUID());
        invitation.setStoreId(actor.storeId());
        invitation.setEmail(email.strip().toLowerCase(Locale.ROOT));
        if (users.existsByEmail(invitation.getEmail())) throw conflict();
        invitation.setRole(role);
        invitation.setSupplierId(supplierId);
        byte[] random = new byte[32];
        new SecureRandom().nextBytes(random);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(random);
        invitation.setTokenHash(hash(token));
        invitation.setCreatedBy(actor.id());
        invitation.setCreatedAt(clock.instant());
        invitation.setExpiresAt(clock.instant().plusSeconds(72 * 3600));
        invitations.save(invitation);
        return new CreatedInvitation(InvitationInfo.from(invitation), token);
    }

    @Transactional
    public JoinInfo inspect(String token) {
        var invitation = usableInvitation(token);
        var store = stores.findStoreReferenceById(invitation.getStoreId()).orElseThrow();
        return new JoinInfo(store.getName(), invitation.getEmail(), invitation.getRole());
    }

    @Transactional
    public String accept(String token, JoinAccountRequest request) {
        var invitation = usableInvitation(token);
        if ("SUPPLIER".equals(invitation.getRole()))
            requireSupplier(invitation.getStoreId(), invitation.getSupplierId());
        register(invitation.getStoreId(), invitation.getEmail(), invitation.getRole(), invitation.getSupplierId(), request);
        invitation.setUsed(true);
        invitations.save(invitation);
        return invitation.getEmail();
    }

    @Transactional
    public String registerCustomer(UUID storeId, String email, JoinAccountRequest request) {
        storeName(storeId);
        register(storeId, email.strip().toLowerCase(Locale.ROOT), "CUSTOMER", null, request);
        return email.strip().toLowerCase(Locale.ROOT);
    }

    private void register(UUID storeId, String email, String role, UUID supplierId, JoinAccountRequest request) {
        String username = request.username().toLowerCase(Locale.ROOT);
        if (users.existsByUsername(username) || users.existsByEmail(email)) throw conflict();
        var user = new AppUser();
        user.setId(UUID.randomUUID());
        user.setStoreId(storeId);
        user.setUsername(username);
        user.setEmail(email);
        user.setRole(role);
        user.setSupplierId(supplierId);
        user.setPasswordHash(encoder.encode(request.password()));
        user.setActive(false);
        try {
            users.saveAndFlush(user);
        } catch (org.springframework.dao.DataIntegrityViolationException exception) {
            throw conflict();
        }
        verification.issueCode(user);
    }

    public String storeName(UUID id) {
        return stores.findStoreReferenceById(id).orElseThrow(() -> new ApiException(
                HttpStatus.NOT_FOUND, "STORE_NOT_FOUND", "This store signup link is unavailable.")).getName();
    }

    @Transactional(readOnly = true)
    public AccessPage<Member> members(int page) {
        var result = users.findStoreMembers(admin().storeId(),
                PageRequest.of(page, 20, Sort.by("username").ascending()));
        return new AccessPage<>(result.map(Member::from).getContent(), page, result.getTotalPages());
    }

    @Transactional(readOnly = true)
    public AccessPage<InvitationInfo> invitationList(int page) {
        var result = invitations.findByStoreId(admin().storeId(),
                PageRequest.of(page, 20, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"))));
        return new AccessPage<>(result.map(InvitationInfo::from).getContent(), page, result.getTotalPages());
    }

    @Transactional
    public void revoke(UUID id) {
        var invitation = invitations.findByStoreIdAndId(admin().storeId(), id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "INVITATION_NOT_FOUND", "Invitation not found."));
        invitation.setUsed(true);
        invitations.save(invitation);
    }

    @Transactional
    public void disable(UUID id) {
        var actor = admin();
        var user = users.findLockedByStoreIdAndId(actor.storeId(), id).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "MEMBER_NOT_FOUND", "Account not found."));
        if ("ADMIN".equals(user.getRole())) throw new ApiException(HttpStatus.CONFLICT,
                "OWNER_PROTECTED", "The store owner cannot be disabled here.");
        if (user.isAccessRevoked()) throw new ApiException(HttpStatus.CONFLICT,
                "ACCOUNT_INACTIVE", "Access has already been removed for this account.");
        user.setActive(false);
        user.setSessionVersion(user.getSessionVersion() + 1);
        user.setAccessRevoked(true);
        users.save(user);
    }

    private AccountInvitation usableInvitation(String token) {
        return invitations.findByTokenHash(hash(token))
                .filter(value -> !value.isUsed() && clock.instant().isBefore(value.getExpiresAt()))
                .orElseThrow(() -> new ApiException(HttpStatus.GONE, "INVITATION_UNAVAILABLE",
                        "This invitation has expired or was already used. Ask the store owner for a new one."));
    }

    private void requireSupplier(UUID storeId, UUID id) {
        if (id == null || suppliers.findByStoreIdAndId(storeId, id).filter(value -> value.isActive()).isEmpty())
            throw new ApiException(HttpStatus.BAD_REQUEST, "SUPPLIER_INVALID", "Choose an active supplier in this store.");
    }

    private String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException exception) { throw new IllegalStateException(exception); }
    }
    private ApiException conflict() {
        return new ApiException(HttpStatus.CONFLICT, "ACCOUNT_EXISTS",
                "That email or username is already registered. Sign in or use different details.");
    }
    private ApiException forbidden() {
        return new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "Only the store owner can manage accounts.");
    }
}
