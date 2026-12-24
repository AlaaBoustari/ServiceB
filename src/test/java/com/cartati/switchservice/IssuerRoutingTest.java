package com.cartati.switchservice;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class IssuerRoutingTest {

    @Autowired
    private TestRestTemplate client;

    @Test
    void resolvesTheDemoIssuer() {
        var response = client.getForEntity("/internal/issuer-routes/999999",
                IssuerRoutingController.IssuerRoute.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody())
                .isEqualTo(new IssuerRoutingController.IssuerRoute("cartati-emetteur-demo"));
    }

    @Test
    void returnsNotFoundForAnUnregisteredBin() {
        var response = client.getForEntity("/internal/issuer-routes/999998", String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void rejectsAMalformedBin() {
        var response = client.getForEntity("/internal/issuer-routes/abc", String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }
}
