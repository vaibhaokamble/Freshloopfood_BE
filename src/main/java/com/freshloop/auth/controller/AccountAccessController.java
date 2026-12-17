package com.freshloop.auth.controller;

import com.freshloop.auth.request.JoinAccountRequest;
import com.freshloop.auth.service.AccountAccessService;
import com.freshloop.shared.response.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@Validated
public class AccountAccessController {
    private final AccountAccessService accounts;
    public record Invite(@NotBlank @Email @Size(max = 254) String email,
            @NotBlank String role, UUID supplierId) {}
    public record Token(@NotBlank @Size(max = 100) String token) {}
    public record Accept(@NotBlank @Size(max = 100) String token, @NotNull @Valid JoinAccountRequest account) {}
    public record Customer(@NotNull UUID storeId, @NotBlank @Email @Size(max = 254) String email,
            @NotNull @Valid JoinAccountRequest account) {}
    public record StoreInfo(UUID id, String name) {}
    public record Registered(String email) {}

    @PostMapping("/api/v1/team/invitations")
    public ApiResponse<AccountAccessService.CreatedInvitation> invite(@RequestBody @Valid Invite request) {
        return new ApiResponse<>(200, "Invitation created. Share the link with this person.",
                accounts.invite(request.email(), request.role(), request.supplierId()));
    }
    @GetMapping("/api/v1/team/members")
    public ApiResponse<AccountAccessService.AccessPage<AccountAccessService.Member>> members(
            @RequestParam(defaultValue = "0") @Min(0) int page) {
        return new ApiResponse<>(200, "Store accounts.", accounts.members(page));
    }
    @GetMapping("/api/v1/team/invitations")
    public ApiResponse<AccountAccessService.AccessPage<AccountAccessService.InvitationInfo>> invitations(
            @RequestParam(defaultValue = "0") @Min(0) int page) {
        return new ApiResponse<>(200, "Store invitations.", accounts.invitationList(page));
    }
    @DeleteMapping("/api/v1/team/invitations/{id}")
    public ApiResponse<Void> revoke(@PathVariable UUID id) {
        accounts.revoke(id);
        return new ApiResponse<>(200, "Invitation revoked.", null);
    }
    @PostMapping("/api/v1/team/members/{id}/disable")
    public ApiResponse<Void> disable(@PathVariable UUID id) {
        accounts.disable(id);
        return new ApiResponse<>(200, "Account access removed.", null);
    }
    @PostMapping("/api/v1/auth/invitations/inspect")
    public ApiResponse<AccountAccessService.JoinInfo> inspect(@RequestBody @Valid Token request) {
        return new ApiResponse<>(200, "Invitation details.", accounts.inspect(request.token()));
    }
    @PostMapping("/api/v1/auth/invitations/accept")
    public ApiResponse<Registered> accept(@RequestBody @Valid Accept request) {
        return new ApiResponse<>(200, "Verify your email to finish.", new Registered(accounts.accept(request.token(), request.account())));
    }
    @GetMapping("/api/v1/auth/customer-store/{id}")
    public ApiResponse<StoreInfo> store(@PathVariable UUID id) {
        return new ApiResponse<>(200, "Store details.", new StoreInfo(id, accounts.storeName(id)));
    }
    @PostMapping("/api/v1/auth/customer-signup")
    public ApiResponse<Registered> customer(@RequestBody @Valid Customer request) {
        return new ApiResponse<>(200, "Verify your email to finish.",
                new Registered(accounts.registerCustomer(request.storeId(), request.email(), request.account())));
    }
}
