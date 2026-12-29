package com.freshloop.catalog.service;

import com.freshloop.shared.error.ApiException;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
public class ProductImageStorage {
    private static final String BUCKET = "freshloop-product-images";
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final String projectUrl;
    private final String secretKey;

    public ProductImageStorage(
            @Value("${freshloop.supabase.url:}") String projectUrl,
            @Value("${freshloop.supabase.secret-key:}") String secretKey) {
        this.projectUrl = projectUrl.replaceAll("/+$", "");
        this.secretKey = secretKey;
    }

    public void upload(String path, String contentType, byte[] bytes) {
        var request = authorized(objectUrl(path)).header("Content-Type", contentType)
                .POST(HttpRequest.BodyPublishers.ofByteArray(bytes)).build();
        send(request, HttpResponse.BodyHandlers.discarding());
    }

    public byte[] download(String path) {
        var request = authorized(projectUrl + "/storage/v1/object/authenticated/" + BUCKET + "/" + path)
                .GET().build();
        return send(request, HttpResponse.BodyHandlers.ofByteArray()).body();
    }

    public void delete(String path) {
        var request = authorized(objectUrl(path)).DELETE().build();
        send(request, HttpResponse.BodyHandlers.discarding());
    }

    private String objectUrl(String path) {
        return projectUrl + "/storage/v1/object/" + BUCKET + "/" + path;
    }

    private HttpRequest.Builder authorized(String url) {
        if (projectUrl.isBlank() || secretKey.isBlank()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "STORAGE_NOT_CONFIGURED",
                    "Product image storage is not configured.");
        }
        return HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(15))
                .header("apikey", secretKey);
    }

    private <T> HttpResponse<T> send(HttpRequest request, HttpResponse.BodyHandler<T> handler) {
        try {
            var response = http.send(request, handler);
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new ApiException(HttpStatus.BAD_GATEWAY, "STORAGE_ERROR",
                        "Product image storage request failed (HTTP " + response.statusCode() + ").");
            }
            return response;
        } catch (IOException exception) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "STORAGE_ERROR", "Product image storage is unavailable.");
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new ApiException(HttpStatus.BAD_GATEWAY, "STORAGE_ERROR", "Product image storage was interrupted.");
        }
    }
}
