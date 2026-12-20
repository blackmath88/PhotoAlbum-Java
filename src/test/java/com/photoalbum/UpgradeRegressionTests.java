package com.photoalbum;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Covers the behaviour most exposed by the Spring Boot 2.7 -> 4.0 upgrade:
 * security rules, JSON serialisation, Thymeleaf rendering, native queries
 * and BLOB round-tripping.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class UpgradeRegressionTests {

    // 1x1 PNG
    private static final byte[] PNG = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==");

    private static final String ADMIN = "Basic " + Base64.getEncoder()
            .encodeToString("admin:test-admin-password".getBytes(StandardCharsets.UTF_8));

    private static final Pattern ID = Pattern.compile("\"id\":\"([0-9a-f-]{36})\"");

    @Autowired
    private MockMvc mockMvc;

    @Test
    void anonymousUploadIsRejected() throws Exception {
        mockMvc.perform(multipart("/upload").file(png("anon.png")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void authenticatedUploadReturnsJsonWithIsoTimestamp() throws Exception {
        mockMvc.perform(multipart("/upload").file(png("json.png")).header(HttpHeaders.AUTHORIZATION, ADMIN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.uploadedPhotos[0].originalFileName").value("json.png"))
                .andExpect(jsonPath("$.uploadedPhotos[0].width").value(1))
                .andExpect(jsonPath("$.uploadedPhotos[0].uploadedAt")
                        .value(org.hamcrest.Matchers.matchesPattern("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d+)?")))
                .andExpect(jsonPath("$.failedUploads").isEmpty());
    }

    @Test
    void uploadedPhotoIsRenderedServedAndNavigable() throws Exception {
        String older = upload("older.png");
        String newer = upload("newer.png");

        // Gallery: Thymeleaf #temporals and T(java.lang.Math) expressions
        mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("/detail/" + newer)))
                .andExpect(content().string(org.hamcrest.Matchers.containsString(" KB")));

        // BLOB round trip
        mockMvc.perform(get("/photo/" + older))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("image/png"))
                .andExpect(content().bytes(PNG));

        // Native "before"/"after" queries drive the navigation links
        mockMvc.perform(get("/detail/" + newer))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("/detail/" + older)));
        mockMvc.perform(get("/detail/" + older))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("/detail/" + newer)));
    }

    @Test
    void deleteRequiresAuthenticationAndRemovesPhoto() throws Exception {
        String id = upload("delete-me.png");

        mockMvc.perform(post("/detail/" + id + "/delete"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/detail/" + id + "/delete").header(HttpHeaders.AUTHORIZATION, ADMIN))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/"));

        mockMvc.perform(get("/photo/" + id))
                .andExpect(status().isNotFound());
    }

    private MockMultipartFile png(String name) {
        return new MockMultipartFile("files", name, "image/png", PNG);
    }

    private String upload(String name) throws Exception {
        MvcResult result = mockMvc.perform(multipart("/upload").file(png(name)).header(HttpHeaders.AUTHORIZATION, ADMIN))
                .andExpect(status().isOk())
                .andReturn();
        Matcher m = ID.matcher(result.getResponse().getContentAsString());
        assertThat(m.find()).as("photo id in upload response").isTrue();
        return m.group(1);
    }
}
