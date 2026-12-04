package com.freshloop.sales.controller;

import com.freshloop.FreshLoopApplication;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.*;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.ConfigurableWebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class SaleControllerIntegrationTest {
    private static ConfigurableWebApplicationContext application;
    private static MockMvc httpClient;
    private static JdbcClient database;
    private static ObjectMapper objectMapper;
    private static MutableClock testClock;
    private UUID storeId, productId, supplierId;
    private final List<UUID> receiptIdentifiers = new ArrayList<>();
    private final LocalDate today = LocalDate.of(2026,12,5);

    static class MutableClock extends Clock {
        private final AtomicReference<Instant> instant;
        private final ZoneId zone;
        MutableClock(){this(new AtomicReference<>(Instant.parse("2026-12-04T19:30:00Z")),ZoneOffset.UTC);}
        private MutableClock(AtomicReference<Instant> instant,ZoneId zone){this.instant=instant;this.zone=zone;}
        void setInstant(String value){instant.set(Instant.parse(value));}
        @Override public ZoneId getZone(){return zone;}
        @Override public Clock withZone(ZoneId zoneId){return new MutableClock(instant,zoneId);}
        @Override public Instant instant(){return instant.get();}
    }
    @TestConfiguration
    static class ClockConfiguration {@Bean @Primary MutableClock salesTestClock(){return new MutableClock();}}

    @BeforeAll static void startApplication(){
        application=(ConfigurableWebApplicationContext)new SpringApplicationBuilder(FreshLoopApplication.class,ClockConfiguration.class).run("--server.port=0","--server.address=127.0.0.1");
        httpClient=MockMvcBuilders.webAppContextSetup(application).build();database=application.getBean(JdbcClient.class);
        objectMapper=application.getBean(ObjectMapper.class);testClock=application.getBean(MutableClock.class);
    }
    @AfterAll static void closeApplication(){if(application!=null)application.close();}
    @BeforeEach void createFixtures(){
        testClock.setInstant("2026-12-04T19:30:00Z");
        storeId=database.sql("SELECT id FROM store ORDER BY created_at,id LIMIT 1").query(UUID.class).single();
        productId=database.sql("INSERT INTO product(store_id,sku,name,unit,selling_price) VALUES(?,?,'Sales milk','packet',30) RETURNING id").params(storeId,UUID.randomUUID().toString().toUpperCase()).query(UUID.class).single();
        supplierId=database.sql("INSERT INTO supplier(store_id,name) VALUES(?,'Sales dairy') RETURNING id").param(storeId).query(UUID.class).single();
    }
    private JsonNode data(MvcResult result)throws Exception{return objectMapper.readTree(result.getResponse().getContentAsString()).get("data");}
    private JsonNode receive(String code,long quantity,int expiryDays)throws Exception{return receive(code,quantity,expiryDays,today);}
    private JsonNode receive(String code,long quantity,int expiryDays,LocalDate receivedOn)throws Exception{
        var result=httpClient.perform(post("/api/v1/receipts").header("Idempotency-Key",UUID.randomUUID()).contentType("application/json")
                .content("{\"productId\":\""+productId+"\",\"supplierId\":\""+supplierId+"\",\"batchCode\":\""+code+"\",\"quantity\":"+quantity+",\"unitCost\":\"22.00\",\"receivedOn\":\""+receivedOn+"\",\"expiresOn\":\""+today.plusDays(expiryDays)+"\"}"))
                .andExpect(status().isCreated()).andReturn();
        var receipt=data(result);receiptIdentifiers.add(UUID.fromString(receipt.get("receiptId").asText()));return receipt;
    }
    private MvcResult sell(String key,long quantity)throws Exception{return httpClient.perform(post("/api/v1/sales").header("Idempotency-Key",key).contentType("application/json").content("{\"productId\":\""+productId+"\",\"quantity\":"+quantity+"}")).andReturn();}
    private long saleCount(){return database.sql("SELECT count(*) FROM sale WHERE product_id = ?").param(productId).query(Long.class).single();}
    private long revision(){return database.sql("SELECT inventory_revision FROM store WHERE id = ?").param(storeId).query(Long.class).single();}
    private long balance(String batchId){return database.sql("SELECT available_quantity FROM inventory_batch WHERE id = ?").param(UUID.fromString(batchId)).query(Long.class).single();}
    private void reconcile(){assertThat(database.sql("SELECT count(*) FROM inventory_batch b WHERE product_id = ? AND available_quantity <> (SELECT coalesce(sum(delta),0) FROM stock_movement WHERE batch_id=b.id)").param(productId).query(Long.class).single()).isZero();}
    @AfterEach void removeFixtures(){
        if(database.sql("SELECT to_regclass('sale') IS NOT NULL").query(Boolean.class).single()) {
        database.sql("DELETE FROM idempotency_record WHERE resource_id IN (SELECT id FROM sale WHERE product_id = ?)").param(productId).update();
        database.sql("DELETE FROM audit_event WHERE entity_id IN (SELECT id FROM sale WHERE product_id = ?)").param(productId).update();
        database.sql("DELETE FROM stock_movement WHERE sale_id IN (SELECT id FROM sale WHERE product_id = ?)").param(productId).update();
        database.sql("DELETE FROM sale_allocation WHERE sale_id IN (SELECT id FROM sale WHERE product_id = ?)").param(productId).update();
        database.sql("DELETE FROM sale WHERE product_id = ?").param(productId).update();
        }
        for(UUID receiptId:receiptIdentifiers){
            database.sql("DELETE FROM audit_event WHERE entity_id = ? OR entity_id IN (SELECT id FROM inventory_batch WHERE receipt_id = ?)").params(receiptId,receiptId).update();
            database.sql("DELETE FROM idempotency_record WHERE resource_id = ?").param(receiptId).update();
            database.sql("DELETE FROM stock_movement WHERE receipt_id = ?").param(receiptId).update();
            database.sql("DELETE FROM inventory_batch WHERE receipt_id = ?").param(receiptId).update();
            database.sql("DELETE FROM receipt WHERE id = ?").param(receiptId).update();
        }
        database.sql("DELETE FROM product WHERE id = ?").param(productId).update();database.sql("DELETE FROM supplier WHERE id = ?").param(supplierId).update();
    }
    @Test void saleSplitsEarliestExpiryAndSurvivesRestartWithCapturedPrice()throws Exception{
        var first=receive("MILK-A",40,2);var second=receive("MILK-B",35,5);long previousRevision=revision();
        var result=sell(UUID.randomUUID().toString(),50);assertThat(result.getResponse().getStatus()).isEqualTo(201);
        var sale=data(result);assertThat(sale.get("unitPrice").asText()).isEqualTo("30.00");assertThat(sale.get("total").asText()).isEqualTo("1500.00");
        assertThat(sale.get("allocations").get(0).get("batchCode").asText()).isEqualTo("MILK-A");
        assertThat(sale.get("allocations").get(0).get("quantity").asLong()).isEqualTo(40);
        assertThat(sale.get("allocations").get(1).get("quantity").asLong()).isEqualTo(10);
        assertThat(balance(first.get("batchId").asText())).isZero();assertThat(balance(second.get("batchId").asText())).isEqualTo(25);
        assertThat(revision()).isEqualTo(previousRevision+1);reconcile();
        httpClient.perform(get("/api/v1/batches/"+first.get("batchId").asText()+"/movements")).andExpect(status().isOk()).andExpect(jsonPath("$.data.items[0].type").value("SALE")).andExpect(jsonPath("$.data.items[0].delta").value(-40));
        database.sql("UPDATE product SET selling_price=35,name='Renamed milk' WHERE id = ?").param(productId).update();
        String saleId=sale.get("id").asText();assertThat(result.getResponse().getHeader("Location")).isEqualTo("/api/v1/sales/"+saleId);
        application.close();startApplication();
        httpClient.perform(get("/api/v1/sales/"+saleId)).andExpect(status().isOk()).andExpect(jsonPath("$.data.unitPrice").value("30.00")).andExpect(jsonPath("$.data.total").value("1500.00")).andExpect(jsonPath("$.data.productName").value("Sales milk"));
        httpClient.perform(get("/api/v1/sales/availability").param("productId",productId.toString())).andExpect(jsonPath("$.data.saleableQuantity").value(25));
    }
    @Test void insufficientStockLeavesNoSaleAndSameKeyCanSucceedAfterReceiving()throws Exception{
        receive("LIMITED",5,3);long previousRevision=revision();String key=UUID.randomUUID().toString();
        var failure=sell(key,6);assertThat(failure.getResponse().getStatus()).isEqualTo(409);assertThat(objectMapper.readTree(failure.getResponse().getContentAsString()).get("code").asText()).isEqualTo("INSUFFICIENT_STOCK");
        assertThat(saleCount()).isZero();assertThat(revision()).isEqualTo(previousRevision);
        assertThat(database.sql("SELECT count(*) FROM idempotency_record WHERE request_key = ?").param(key).query(Long.class).single()).isZero();
        receive("EXTRA",2,4);assertThat(sell(key,6).getResponse().getStatus()).isEqualTo(201);reconcile();
    }
    @Test void blockedExpiredAndInactiveProductsAreNotSold()throws Exception{
        var blocked=receive("BLOCKED",10,1);var expired=receive("EXPIRED",10,1);var valid=receive("VALID",5,4);
        httpClient.perform(patch("/api/v1/batches/"+blocked.get("batchId").asText()+"/status").contentType("application/json").content("{\"status\":\"BLOCKED\",\"reason\":\"Inspection\",\"version\":0}")).andExpect(status().isOk());
        database.sql("UPDATE inventory_batch SET received_on=?,expires_on=? WHERE id=?").params(today.minusDays(2),today,UUID.fromString(expired.get("batchId").asText())).update();
        httpClient.perform(get("/api/v1/sales/availability").param("productId",productId.toString())).andExpect(status().isOk()).andExpect(jsonPath("$.data.saleableQuantity").value(5));
        assertThat(sell(UUID.randomUUID().toString(),4).getResponse().getStatus()).isEqualTo(201);
        assertThat(balance(blocked.get("batchId").asText())).isEqualTo(10);assertThat(balance(expired.get("batchId").asText())).isEqualTo(10);assertThat(balance(valid.get("batchId").asText())).isEqualTo(1);
        database.sql("UPDATE product SET active=false WHERE id=?").param(productId).update();assertThat(sell(UUID.randomUUID().toString(),1).getResponse().getStatus()).isEqualTo(409);reconcile();
    }
    @Test void sameKeySequentialAndConcurrentRetriesDeductOnlyOnce()throws Exception{
        receive("RETRY",5,3);String key=UUID.randomUUID().toString();var start=new CountDownLatch(1);
        MvcResult original;
        try(var executor=Executors.newFixedThreadPool(2)){
            var first=executor.submit(()->{start.await();return sell(key,4);});var second=executor.submit(()->{start.await();return sell(key,4);});start.countDown();
            original=first.get(30,TimeUnit.SECONDS);var replay=second.get(30,TimeUnit.SECONDS);
            assertThat(original.getResponse().getStatus()).isEqualTo(201);assertThat(replay.getResponse().getStatus()).isEqualTo(201);
            assertThat(replay.getResponse().getContentAsString()).isEqualTo(original.getResponse().getContentAsString());
            assertThat(List.of(original.getResponse().getHeader("Idempotency-Replayed"),replay.getResponse().getHeader("Idempotency-Replayed"))).containsExactlyInAnyOrder("true","false");
        }
        assertThat(sell(key,3).getResponse().getStatus()).isEqualTo(409);
        testClock.setInstant("2026-12-20T19:30:00Z");database.sql("UPDATE product SET active=false,selling_price=99 WHERE id=?").param(productId).update();
        assertThat(sell(key,4).getResponse().getContentAsString()).isEqualTo(original.getResponse().getContentAsString());assertThat(saleCount()).isEqualTo(1);reconcile();
    }
    @Test void twoIndependentSalesCannotOversellFiveUnits()throws Exception{
        var receipt=receive("RACE",5,3);var start=new CountDownLatch(1);
        try(var executor=Executors.newFixedThreadPool(2)){
            var first=executor.submit(()->{start.await();return sell(UUID.randomUUID().toString(),4).getResponse().getStatus();});var second=executor.submit(()->{start.await();return sell(UUID.randomUUID().toString(),4).getResponse().getStatus();});start.countDown();
            assertThat(List.of(first.get(30,TimeUnit.SECONDS),second.get(30,TimeUnit.SECONDS))).containsExactlyInAnyOrder(201,409);
        }
        assertThat(balance(receipt.get("batchId").asText())).isEqualTo(1);assertThat(saleCount()).isEqualTo(1);reconcile();
    }
    private void assertRollback(String table,String condition)throws Exception{
        var first=receive("ROLLBACK-A",3,2);var second=receive("ROLLBACK-B",3,4);String key=UUID.randomUUID().toString();long previousRevision=revision();
        String trigger="reject_sale_"+UUID.randomUUID().toString().replace("-","");
        database.sql("CREATE FUNCTION "+trigger+"() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN IF "+condition+" THEN RAISE EXCEPTION 'Intentional sale failure'; END IF; RETURN NEW; END $$").update();
        database.sql("CREATE TRIGGER "+trigger+" BEFORE INSERT ON "+table+" FOR EACH ROW EXECUTE FUNCTION "+trigger+"()").update();
        try{assertThat(sell(key,5).getResponse().getStatus()).isEqualTo(500);assertThat(saleCount()).isZero();assertThat(revision()).isEqualTo(previousRevision);assertThat(balance(first.get("batchId").asText())).isEqualTo(3);assertThat(balance(second.get("batchId").asText())).isEqualTo(3);reconcile();}
        finally{database.sql("DROP TRIGGER "+trigger+" ON "+table).update();database.sql("DROP FUNCTION "+trigger+"()").update();}
        assertThat(sell(key,5).getResponse().getStatus()).isEqualTo(201);reconcile();
    }
    @Test void failedMovementRollsBackAllAllocations()throws Exception{assertRollback("stock_movement","NEW.type='SALE'");}
    @Test void failedAuditRollsBackSaleAndStock()throws Exception{assertRollback("audit_event","NEW.action='RECORD_SALE'");}
    @Test void invalidInputsAndMoneyOverflowFailWithoutWrites()throws Exception{
        receive("VALIDATION",5,3);
        for(String invalid:List.of("{}","{\"productId\":\""+productId+"\",\"quantity\":0}","{\"productId\":\""+productId+"\",\"quantity\":1000001}","{\"productId\":\""+productId+"\",\"quantity\":1.5}","{\"productId\":\""+productId+"\",\"quantity\":\"1\"}","{\"productId\":\""+productId+"\",\"quantity\":1,\"unitPrice\":\"1.00\"}"))
            httpClient.perform(post("/api/v1/sales").header("Idempotency-Key",UUID.randomUUID()).contentType("application/json").content(invalid)).andExpect(status().isBadRequest());
        httpClient.perform(post("/api/v1/sales").contentType("application/json").content("{\"productId\":\""+productId+"\",\"quantity\":1}")).andExpect(status().isBadRequest());
        database.sql("UPDATE product SET selling_price=999999999999.99 WHERE id=?").param(productId).update();assertThat(sell(UUID.randomUUID().toString(),2).getResponse().getStatus()).isEqualTo(400);assertThat(saleCount()).isZero();reconcile();
    }
    @Test void clockBoundariesControlEligibilityAndStoreDateHistory()throws Exception{
        var receipt=receive("MIDNIGHT",5,1);testClock.setInstant("2026-12-05T18:29:59Z");assertThat(sell(UUID.randomUUID().toString(),1).getResponse().getStatus()).isEqualTo(201);
        testClock.setInstant("2026-12-05T18:30:00Z");httpClient.perform(get("/api/v1/sales/availability").param("productId",productId.toString())).andExpect(jsonPath("$.data.saleableQuantity").value(0));
        assertThat(sell(UUID.randomUUID().toString(),1).getResponse().getStatus()).isEqualTo(409);
        receive("AFTER-MIDNIGHT",2,5);assertThat(sell(UUID.randomUUID().toString(),1).getResponse().getStatus()).isEqualTo(201);
        httpClient.perform(get("/api/v1/sales").param("productId",productId.toString()).param("from","2026-12-05").param("to","2026-12-05")).andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(1));
        httpClient.perform(get("/api/v1/sales").param("productId",productId.toString()).param("from","2026-12-06").param("to","2026-12-06")).andExpect(jsonPath("$.data.totalElements").value(1));
        for(String[] range:List.of(new String[]{"2026-12-06","2026-12-05"},new String[]{"2025-01-01","2026-12-05"}))httpClient.perform(get("/api/v1/sales").param("from",range[0]).param("to",range[1])).andExpect(status().isBadRequest());
        assertThat(balance(receipt.get("batchId").asText())).isEqualTo(4);reconcile();
    }
    @Test void otherStoreResourcesAreNotSoldOrDisclosed()throws Exception{
        receive("ISOLATION",5,3);var result=sell(UUID.randomUUID().toString(),1);assertThat(result.getResponse().getStatus()).isEqualTo(201);String saleId=data(result).get("id").asText();
        UUID selectedStoreId=database.sql("INSERT INTO store(name,timezone,currency,created_at) VALUES('Sales isolation','Asia/Kolkata','INR','1900-01-01T00:00:00Z') RETURNING id").query(UUID.class).single();
        database.sql("INSERT INTO app_user(store_id,username,password_hash,role,active) VALUES(?,?,'!disabled!','ADMIN',false)").params(selectedStoreId,"local-development-"+selectedStoreId).update();
        try{assertThat(sell(UUID.randomUUID().toString(),1).getResponse().getStatus()).isEqualTo(404);httpClient.perform(get("/api/v1/sales/"+saleId)).andExpect(status().isNotFound());httpClient.perform(get("/api/v1/sales/availability").param("productId",productId.toString())).andExpect(status().isNotFound());httpClient.perform(get("/api/v1/sales")).andExpect(jsonPath("$.data.totalElements").value(0));}
        finally{database.sql("DELETE FROM app_user WHERE store_id=?").param(selectedStoreId).update();database.sql("DELETE FROM store WHERE id=?").param(selectedStoreId).update();}
    }
    @Test void equalExpiryUsesReceivedDateThenUuidForAllocationOrder()throws Exception{
        var older=receive("TIE-OLDER",1,3,today.minusDays(1));var first=receive("TIE-ONE",1,3);var second=receive("TIE-TWO",1,3);
        var result=sell(UUID.randomUUID().toString(),3);assertThat(result.getResponse().getStatus()).isEqualTo(201);var allocations=data(result).get("allocations");
        assertThat(allocations.get(0).get("batchId").asText()).isEqualTo(older.get("batchId").asText());
        var expected=List.of(first.get("batchId").asText(),second.get("batchId").asText()).stream().sorted().toList();
        assertThat(List.of(allocations.get(1).get("batchId").asText(),allocations.get(2).get("batchId").asText())).isEqualTo(expected);reconcile();
    }
    @Test void saleRacingBatchBlockingFollowsOneSerialOrder()throws Exception{
        var receipt=receive("BLOCK-RACE",5,3);var start=new CountDownLatch(1);
        try(var executor=Executors.newFixedThreadPool(2)){
            var sale=executor.submit(()->{start.await();return sell(UUID.randomUUID().toString(),4).getResponse().getStatus();});
            var block=executor.submit(()->{start.await();return httpClient.perform(patch("/api/v1/batches/"+receipt.get("batchId").asText()+"/status").contentType("application/json").content("{\"status\":\"BLOCKED\",\"reason\":\"Concurrent inspection\",\"version\":0}")).andReturn().getResponse().getStatus();});
            start.countDown();int saleStatus=sale.get(30,TimeUnit.SECONDS),blockStatus=block.get(30,TimeUnit.SECONDS);
            assertThat(List.of(saleStatus,blockStatus)).isIn(List.of(201,409),List.of(409,200));
            assertThat(balance(receipt.get("batchId").asText())).isEqualTo(saleStatus==201?1:5);reconcile();
        }
    }
    @Test void historyRejectsUnsupportedCalendarYearsBeforeDateArithmetic()throws Exception{
        httpClient.perform(get("/api/v1/sales").param("to",LocalDate.MIN.toString())).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        httpClient.perform(get("/api/v1/sales").param("from",LocalDate.MIN.toString())).andExpect(status().isBadRequest());
        httpClient.perform(get("/api/v1/sales").param("to",LocalDate.MAX.toString())).andExpect(status().isBadRequest());
    }
}
