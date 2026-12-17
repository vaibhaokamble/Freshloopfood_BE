package com.freshloop.auth.service;

import com.freshloop.FreshLoopApplication;
import com.freshloop.auth.controller.AccountPortalController;
import com.freshloop.auth.repository.AppUserRepository;
import com.freshloop.auth.request.JoinAccountRequest;
import com.freshloop.shared.error.ApiException;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@EnabledIfEnvironmentVariable(named = "FRESHLOOP_DB_URL", matches = "jdbc:postgresql://[^/]+/[A-Za-z0-9_-]*_test(?:\\?.*)?")
class AccountAccessPostgresTest {
    @TestConfiguration static class MailFixture {
        @Bean @Primary JavaMailSender testMail() { return mock(JavaMailSender.class); }
    }
    void signIn(UUID id, UUID store, String role) {
        var user = new AuthenticatedUser(id, store, "test-" + id, "", role, true);
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(user, null, user.getAuthorities()));
    }
    @Test void realSignupVerificationInvitationRacesPortalsAndRevocation() throws Exception {
        try (var app = new SpringApplicationBuilder(FreshLoopApplication.class).sources(MailFixture.class)
                .run("--server.port=0", "--server.address=127.0.0.1", "--freshloop.mail.from=qa@example.test")) {
            var db = app.getBean(JdbcClient.class);
            var accounts = app.getBean(AccountAccessService.class);
            var users = app.getBean(AppUserRepository.class);
            var verification = app.getBean(EmailVerificationService.class);
            var mail = app.getBean(JavaMailSender.class);
            Map<String, String> codes = new ConcurrentHashMap<>();
            doAnswer(call -> {
                var message = call.getArgument(0, SimpleMailMessage.class);
                codes.put(message.getTo()[0], message.getText().replaceAll("(?s).*?([0-9]{6}).*", "$1"));
                return null;
            }).when(mail).send(any(SimpleMailMessage.class));
            UUID store = UUID.randomUUID(), otherStore = UUID.randomUUID(), owner = UUID.randomUUID();
            db.sql("INSERT INTO store(id,name,timezone,currency) VALUES(?,'Access QA','Asia/Kolkata','INR'),(?,'Other QA','Asia/Kolkata','INR')")
                    .params(store, otherStore).update();
            db.sql("INSERT INTO app_user(id,store_id,username,password_hash,role) VALUES(?,?,?,'!test!','ADMIN')")
                    .params(owner, store, "owner-" + owner).update();
            signIn(owner, store, "ADMIN");
            String suffix = UUID.randomUUID().toString().substring(0, 8);
            var signup = app.getBean(SignUpService.class);
            String signupEmail = "owner" + suffix + "@example.test";
            var newOwner = signup.signUp(new com.freshloop.auth.request.SignUpRequest(
                    "OTP signup QA", "owner" + suffix, signupEmail, "test-password-123"));
            assertThat(newOwner.enabled()).isFalse();
            assertThat(codes.get(signupEmail)).matches("[0-9]{6}");
            verification.verify(signupEmail, codes.get(signupEmail));
            assertThat(users.findByEmail(signupEmail).orElseThrow().isActive()).isTrue();
            assertThatThrownBy(() -> verification.resend(signupEmail)).isInstanceOf(ApiException.class);
            assertThatThrownBy(() -> verification.resend("missing" + suffix + "@example.test")).isInstanceOf(ApiException.class);
            long storeCount = db.sql("SELECT count(*) FROM store").query(Long.class).single();
            String failedEmail = "mail-failure" + suffix + "@example.test";
            doThrow(new org.springframework.mail.MailSendException("Simulated delivery failure"))
                    .when(mail).send(org.mockito.ArgumentMatchers.<SimpleMailMessage>argThat(
                            message -> message != null && failedEmail.equals(message.getTo()[0])));
            assertThatThrownBy(() -> signup.signUp(new com.freshloop.auth.request.SignUpRequest(
                    "Failed signup QA", "failed" + suffix, failedEmail, "test-password-123")))
                    .isInstanceOf(org.springframework.mail.MailSendException.class);
            assertThat(users.findByEmail(failedEmail)).isEmpty();
            assertThat(db.sql("SELECT count(*) FROM store").query(Long.class).single()).isEqualTo(storeCount);
            for (String role : new String[]{"MANAGER", "CLERK", "SUPPLIER"}) {
                UUID supplier = null;
                if (role.equals("SUPPLIER")) {
                    supplier = UUID.randomUUID();
                    db.sql("INSERT INTO supplier(id,store_id,name) VALUES(?,?,'Supplier QA')").params(supplier, store).update();
                }
                String email = role.toLowerCase() + suffix + "@example.test";
                var invite = accounts.invite(email, role, supplier);
                assertThat(accounts.inspect(invite.token()).role()).isEqualTo(role);
                var request = new JoinAccountRequest(role.toLowerCase() + suffix, "test-password-123");
                accounts.accept(invite.token(), request);
                assertThatThrownBy(() -> accounts.accept(invite.token(), request)).isInstanceOf(ApiException.class);
                assertThat(users.findByEmail(email).orElseThrow().isActive()).isFalse();
                verification.verify(email, codes.get(email));
                assertThat(users.findByEmail(email).orElseThrow().isActive()).isTrue();
            }
            String email = "race" + suffix + "@example.test";
            var invite = accounts.invite(email, "CLERK", null);
            var executor = Executors.newFixedThreadPool(2);
            try {
                var start = new CountDownLatch(1);
                Callable<Boolean> accept = () -> {
                    start.await();
                    try { accounts.accept(invite.token(), new JoinAccountRequest("race" + suffix, "test-password-123")); return true; }
                    catch (ApiException exception) { return false; }
                };
                var first = executor.submit(accept); var second = executor.submit(accept); start.countDown();
                assertThat(List.of(first.get(30, TimeUnit.SECONDS), second.get(30, TimeUnit.SECONDS)))
                        .containsExactlyInAnyOrder(true, false);
            } finally { executor.shutdownNow(); }
            var clerk = users.findByEmail(email).orElseThrow();
            accounts.disable(clerk.getId());
            assertThatThrownBy(() -> verification.resend(email)).isInstanceOf(ApiException.class);
            assertThatThrownBy(() -> verification.verify(email, codes.get(email))).isInstanceOf(ApiException.class);
            assertThat(users.findById(clerk.getId()).orElseThrow().isAccessRevoked()).isTrue();

            String customerEmail = "customer" + suffix + "@example.test";
            accounts.registerCustomer(store, customerEmail, new JoinAccountRequest("customer" + suffix, "test-password-123"));
            verification.verify(customerEmail, codes.get(customerEmail));
            var customer = users.findByEmail(customerEmail).orElseThrow();
            db.sql("INSERT INTO product(store_id,sku,name,unit,selling_price) VALUES(?,'ACCESS-MILK','Milk','packet',30),(?,'PRIVATE','Other store','packet',40)")
                    .params(store, otherStore).update();
            signIn(customer.getId(), store, "CUSTOMER");
            var portal = app.getBean(AccountPortalController.class);
            assertThat(portal.catalog(0).data().items()).extracting(AccountPortalController.CatalogItem::name).containsExactly("Milk");
            assertThatThrownBy(() -> portal.supplierOrders(0)).isInstanceOf(ApiException.class);
            var supplierAccount = users.findByEmail("supplier" + suffix + "@example.test").orElseThrow();
            UUID otherSupplier = UUID.randomUUID();
            db.sql("INSERT INTO supplier(id,store_id,name) VALUES(?,?,'Private supplier')").params(otherSupplier, store).update();
            UUID product = db.sql("SELECT id FROM product WHERE store_id=? AND sku='ACCESS-MILK'").param(store).query(UUID.class).single();
            for (UUID supplierId : new UUID[]{supplierAccount.getSupplierId(), otherSupplier}) {
                db.sql("INSERT INTO purchase_order(id,store_id,reference,product_id,supplier_id,product_name,sku,unit,supplier_name,ordered_quantity,created_by,created_at) "
                        + "VALUES(?,?,?,?,?,'Milk','ACCESS-MILK','packet','Supplier',10,?,now())")
                        .params(UUID.randomUUID(), store, supplierId.equals(otherSupplier) ? "PRIVATE" : "VISIBLE", product, supplierId, owner).update();
            }
            signIn(supplierAccount.getId(), store, "SUPPLIER");
            assertThat(portal.supplierOrders(0).data().items()).extracting(AccountPortalController.SupplierOrder::reference)
                    .containsExactly("VISIBLE");
            assertThatThrownBy(() -> portal.catalog(0)).isInstanceOf(ApiException.class);
            signIn(owner, otherStore, "ADMIN");
            assertThat(accounts.members(0).items()).isEmpty();
            assertThatThrownBy(() -> accounts.disable(customer.getId())).isInstanceOf(ApiException.class);
        } finally { SecurityContextHolder.clearContext(); }
    }
}
