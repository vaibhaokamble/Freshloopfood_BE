package com.freshloop.catalog.service;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ProductImageStorageTest {
    @Test
    void usesPrivateBucketEndpointsAndServerKey() throws Exception {
        var requests = new ArrayList<String>();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/storage/v1/object/", exchange -> {
            requests.add(exchange.getRequestMethod() + " " + exchange.getRequestURI().getPath()
                    + " " + exchange.getRequestHeaders().getFirst("apikey"));
            if (exchange.getRequestMethod().equals("GET")) {
                var image = "image".getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, image.length);
                exchange.getResponseBody().write(image);
            } else {
                exchange.getRequestBody().readAllBytes();
                exchange.sendResponseHeaders(200, -1);
            }
            exchange.close();
        });
        server.start();
        try {
            var storage = new ProductImageStorage("http://127.0.0.1:" + server.getAddress().getPort(), "test-key");
            var path = "stores/store-id/products/product-id/image.jpg";
            storage.upload(path, "image/jpeg", new byte[] {1, 2, 3});
            assertThat(storage.download(path)).isEqualTo("image".getBytes(StandardCharsets.UTF_8));
            storage.delete(path);
            assertThat(requests).containsExactly(
                    "POST /storage/v1/object/freshloop-product-images/" + path + " test-key",
                    "GET /storage/v1/object/authenticated/freshloop-product-images/" + path + " test-key",
                    "DELETE /storage/v1/object/freshloop-product-images/" + path + " test-key");
        } finally {
            server.stop(0);
        }
    }
}
