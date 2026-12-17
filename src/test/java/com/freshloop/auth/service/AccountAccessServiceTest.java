package com.freshloop.auth.service;

import com.freshloop.auth.entity.*;
import com.freshloop.auth.repository.*;
import com.freshloop.auth.request.JoinAccountRequest;
import com.freshloop.settings.repository.StoreRepository;
import com.freshloop.supplier.repository.SupplierRepository;
import com.freshloop.shared.error.ApiException;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.password.PasswordEncoder;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class AccountAccessServiceTest {
    final UUID store = UUID.randomUUID(), actor = UUID.randomUUID();
    final AppUserRepository users = mock(AppUserRepository.class);
    final AccountInvitationRepository invitations = mock(AccountInvitationRepository.class);
    final StoreRepository stores = mock(StoreRepository.class);
    final SupplierRepository suppliers = mock(SupplierRepository.class);
    final CurrentActorService actors = mock(CurrentActorService.class);
    final PasswordEncoder encoder = mock(PasswordEncoder.class);
    final EmailVerificationService verification = mock(EmailVerificationService.class);
    final Instant now = Instant.parse("2026-12-11T06:00:00Z");
    final AccountAccessService service = new AccountAccessService(users, invitations, stores, suppliers, actors,
            encoder, verification, Clock.fixed(now, ZoneOffset.UTC));
    void owner() { when(actors.authenticatedUser()).thenReturn(Optional.of(new AuthenticatedUser(actor, store, "owner", "", "ADMIN", true))); }
    @Test void adminCannotInviteAnOwnerOrLinkAnotherStoresSupplier() {
        owner();
        assertThatThrownBy(() -> service.invite("x@example.test", "ADMIN", null)).isInstanceOf(ApiException.class);
        when(suppliers.findByStoreIdAndId(eq(store), any())).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.invite("x@example.test", "SUPPLIER", UUID.randomUUID())).isInstanceOf(ApiException.class);
        verifyNoInteractions(invitations);
    }
    @Test void invitationStoresOnlyHashAndCannotBeAcceptedAfterExpiryOrUse() {
        owner();
        var created = service.invite("STAFF@example.test", "CLERK", null);
        var capture = ArgumentCaptor.forClass(AccountInvitation.class);
        verify(invitations).save(capture.capture());
        var saved = capture.getValue();
        assertThat(saved.getTokenHash()).hasSize(64).isNotEqualTo(created.token());
        assertThat(saved.getEmail()).isEqualTo("staff@example.test");
        when(invitations.findByTokenHash(any())).thenReturn(Optional.of(saved));
        saved.setExpiresAt(now);
        assertThatThrownBy(() -> service.accept(created.token(), new JoinAccountRequest("cashier", "long-password")))
                .isInstanceOf(ApiException.class);
        saved.setExpiresAt(now.plusSeconds(60)); saved.setUsed(true);
        assertThatThrownBy(() -> service.inspect(created.token())).isInstanceOf(ApiException.class);
        verifyNoInteractions(verification);
    }
    @Test void acceptedInviteFixesEmailStoreAndRoleAndRequiresVerification() {
        var invite = new AccountInvitation();
        invite.setStoreId(store); invite.setEmail("staff@example.test"); invite.setRole("MANAGER");
        invite.setExpiresAt(now.plusSeconds(60));
        when(invitations.findByTokenHash(any())).thenReturn(Optional.of(invite));
        when(encoder.encode(any())).thenReturn("hashed-password");
        service.accept("private-token", new JoinAccountRequest("Keeper", "long-password"));
        var capture = ArgumentCaptor.forClass(AppUser.class); verify(users).saveAndFlush(capture.capture());
        var user = capture.getValue();
        assertThat(user.getRole()).isEqualTo("MANAGER");
        assertThat(user.getStoreId()).isEqualTo(store);
        assertThat(user.getEmail()).isEqualTo("staff@example.test");
        assertThat(user.isActive()).isFalse();
        assertThat(user.getPasswordHash()).isEqualTo("hashed-password");
        assertThat(invite.isUsed()).isTrue();
        verify(verification).issueCode(user);
    }
    @Test void disablingAccountInvalidatesSessionsAndProtectsOwner() {
        owner(); var member = new AppUser(); member.setActive(true); member.setRole("CLERK");
        member.setSessionVersion(4);
        var id = UUID.randomUUID(); when(users.findLockedByStoreIdAndId(store, id)).thenReturn(Optional.of(member));
        service.disable(id);
        assertThat(member.isActive()).isFalse();
        assertThat(member.isAccessRevoked()).isTrue();
        assertThat(member.getSessionVersion()).isEqualTo(5);
        member.setRole("ADMIN");
        assertThatThrownBy(() -> service.disable(id)).isInstanceOf(ApiException.class);
    }
}
