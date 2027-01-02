package com.thali.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.thali.support.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

/** The pages are public static files; the data behind them is not. */
@AutoConfigureMockMvc
class StaticPagesIT extends AbstractIntegrationTest {

    @Autowired MockMvc mockMvc;

    @ParameterizedTest
    @ValueSource(strings = {"/index.html", "/auth.html", "/restaurant.html", "/cart.html", "/order.html", "/orders.html",
        "/owner.html", "/delivery.html", "/admin.html", "/credits.html", "/tour.html"})
    void everyPageIsServedWithoutLoggingIn(String page) throws Exception {
        mockMvc.perform(get(page))
            .andExpect(status().isOk())
            .andExpect(content().contentTypeCompatibleWith("text/html"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/css/style.css", "/js/api.js", "/js/ui.js", "/js/assistant.js", "/js/stomp-lite.js", "/js/payment.js", "/js/vendor/leaflet/leaflet.js", "/js/vendor/leaflet/leaflet.css", "/css/fonts/figtree.woff2", "/images/food/masala-dosa.jpg",
        "/css/tour.css", "/js/tour.js", "/js/tour-frame.js", "/js/vendor/gsap/gsap.min.js", "/images/tour/chicken-biryani.webp", "/images/tour/pieces/basil.svg"})
    void stylesAndScriptsAreServedWithoutLoggingIn(String asset) throws Exception {
        mockMvc.perform(get(asset)).andExpect(status().isOk());
    }

    @Test
    void theRootAddressIsPublicAndShowsTheLandingPage() throws Exception {
        mockMvc.perform(get("/")).andExpect(status().isOk()).andExpect(forwardedUrl("/tour.html"));
    }

    @Test
    void indexIsTheRestaurantListNotTheOldHealthCheck() throws Exception {
        String html = mockMvc.perform(get("/index.html")).andReturn().getResponse().getContentAsString();

        assertThat(html).contains("home.js").doesNotContain("api/health");
    }

    @Test
    void servingPagesDoesNotOpenUpTheApi() throws Exception {
        mockMvc.perform(get("/api/orders")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/owner/orders")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/admin/restaurants")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/users/me")).andExpect(status().isUnauthorized());
    }

    @Test
    void onlyGetIsOpenOnStaticPaths() throws Exception {
        mockMvc.perform(post("/index.html")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/js/api.js")).andExpect(status().isUnauthorized());
    }

    @Test
    void theWebSocketPathIsReachableForTheHandshakeButNotAHiddenApi() throws Exception {
        // a plain GET without upgrade headers is not a handshake, but it must not be answered with 401/403 by HTTP security
        int statusCode = mockMvc.perform(get("/ws")).andReturn().getResponse().getStatus();

        assertThat(statusCode).isNotIn(401, 403);
    }
}
