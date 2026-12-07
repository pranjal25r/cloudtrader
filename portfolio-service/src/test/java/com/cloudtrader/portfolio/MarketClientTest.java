package com.cloudtrader.portfolio;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class MarketClientTest {

    @Test
    void invalidMarketPriceIsReportedAsBadGateway() {
        TestClient testClient = testClient();
        testClient.server.expect(requestTo("http://market/prices/AAPL"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("{\"symbol\":\"AAPL\",\"price\":0}", MediaType.APPLICATION_JSON));

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> testClient.client.latestPrice("AAPL"));
        assertEquals(HttpStatus.BAD_GATEWAY, error.getStatusCode());
        testClient.server.verify();
    }

    @Test
    void responseForAnotherSymbolIsReportedAsBadGateway() {
        TestClient testClient = testClient();
        testClient.server.expect(requestTo("http://market/prices/AAPL"))
                .andRespond(withSuccess("{\"symbol\":\"MSFT\",\"price\":100.00}", MediaType.APPLICATION_JSON));

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> testClient.client.latestPrice("AAPL"));
        assertEquals(HttpStatus.BAD_GATEWAY, error.getStatusCode());
        testClient.server.verify();
    }

    @Test
    void unknownSymbolIsReportedAsBadRequest() {
        TestClient testClient = testClient();
        testClient.server.expect(requestTo("http://market/prices/NOPE"))
                .andRespond(withStatus(HttpStatus.NOT_FOUND));

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> testClient.client.latestPrice("NOPE"));
        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
        testClient.server.verify();
    }

    @Test
    void downstreamTimeoutIsReportedAsServiceUnavailable() {
        TestClient testClient = testClient();
        testClient.server.expect(requestTo("http://market/prices/AAPL"))
                .andRespond(withException(new IOException("Read timed out")));

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> testClient.client.latestPrice("AAPL"));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, error.getStatusCode());
        testClient.server.verify();
    }

    @Test
    void downstreamServerErrorIsReportedAsServiceUnavailable() {
        TestClient testClient = testClient();
        testClient.server.expect(requestTo("http://market/prices/AAPL"))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> testClient.client.latestPrice("AAPL"));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, error.getStatusCode());
        testClient.server.verify();
    }

    private static TestClient testClient() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        return new TestClient(new MarketClient(builder.baseUrl("http://market").build()), server);
    }

    private record TestClient(MarketClient client, MockRestServiceServer server) {
    }
}
