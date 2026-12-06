package com.comparehub.provider.impl;

import com.comparehub.dto.NormalizedProductOfferDto;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.ExpectedCount.twice;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class AmazonProductProviderTest {

    private static final String TOKEN_URL = "https://creatorsapi.amazon/auth/o2/token";
    private static final String SEARCH_URL = "https://creatorsapi.amazon/catalog/v1/searchItems";

    @Test
    void returnsEmptyWhenCredentialsMissingAndNeverReturnsMockCatalog() {
        RestClient restClient = RestClient.builder().build();
        AmazonProductProvider provider = new AmazonProductProvider(
                restClient, new ObjectMapper(), true, "", "", "", TOKEN_URL, SEARCH_URL, 0L);

        assertThat(provider.isLiveMode()).isFalse();
        assertThat(provider.searchProducts("iPhone 15 Pro")).isEmpty();
    }

    @Test
    void authenticatesWithOAuthAndParsesValidInrOffersOnly() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        RestClient restClient = builder.build();

        server.expect(once(), requestTo(TOKEN_URL))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("{\"access_token\":\"tok-123\",\"expires_in\":3600}", MediaType.APPLICATION_JSON));

        String searchResponse = """
                {
                  "searchResult": {
                    "items": [
                      {
                        "asin": "B0CHX1W1XY",
                        "detailPageURL": "https://www.amazon.in/dp/B0CHX1W1XY",
                        "itemInfo": {
                          "title": { "displayValue": "Apple iPhone 15 Pro (128 GB) - Natural Titanium" },
                          "byLineInfo": { "brand": { "displayValue": "Apple" } }
                        },
                        "offersV2": {
                          "listings": [
                            {
                              "price": { "money": { "amount": 127990.0, "currency": "INR" } },
                              "availability": { "type": "Now" }
                            }
                          ]
                        }
                      },
                      {
                        "asin": "B0USDONLY",
                        "detailPageURL": "https://www.amazon.in/dp/B0USDONLY",
                        "itemInfo": {
                          "title": { "displayValue": "Non INR Listing" },
                          "byLineInfo": { "brand": { "displayValue": "Apple" } }
                        },
                        "offersV2": {
                          "listings": [
                            {
                              "price": { "money": { "amount": 999.0, "currency": "USD" } }
                            }
                          ]
                        }
                      }
                    ]
                  }
                }
                """;

        server.expect(once(), requestTo(SEARCH_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer tok-123"))
                .andRespond(withSuccess(searchResponse, MediaType.APPLICATION_JSON));

        AmazonProductProvider provider = new AmazonProductProvider(
                restClient, new ObjectMapper(), true, "cred-id", "cred-secret", "tag-21", TOKEN_URL, SEARCH_URL, 0L);

        assertThat(provider.isLiveMode()).isTrue();
        List<NormalizedProductOfferDto> offers = provider.searchProducts("Apple iPhone 15 Pro", 1, 5);

        assertThat(offers).hasSize(1);
        NormalizedProductOfferDto offer = offers.get(0);
        assertThat(offer.getMerchant()).isEqualTo("Amazon");
        assertThat(offer.getDataSource()).isEqualTo(AmazonProductProvider.DATA_SOURCE);
        assertThat(offer.getCurrency()).isEqualTo("INR");
        assertThat(offer.getPrice()).isEqualByComparingTo(new BigDecimal("127990.0"));
        assertThat(offer.getProductUrl()).isEqualTo("https://www.amazon.in/dp/B0CHX1W1XY");
        assertThat(offer.getInStock()).isTrue();
        assertThat(offer.getLastUpdated()).isNotNull();

        server.verify();
    }

    @Test
    void returnsEmptyOnApiRateLimitOrServerFailure() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        RestClient restClient = builder.build();

        server.expect(once(), requestTo(TOKEN_URL))
                .andRespond(withSuccess("{\"access_token\":\"tok-123\",\"expires_in\":3600}", MediaType.APPLICATION_JSON));
        server.expect(once(), requestTo(SEARCH_URL))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));

        AmazonProductProvider provider = new AmazonProductProvider(
                restClient, new ObjectMapper(), true, "cred-id", "cred-secret", "tag-21", TOKEN_URL, SEARCH_URL, 0L);

        assertThat(provider.searchProducts("Samsung Galaxy S24")).isEmpty();
        server.verify();
    }

    @Test
    void enforcesRateLimitAndReusesCachedOAuthToken() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        RestClient restClient = builder.build();

        server.expect(once(), requestTo(TOKEN_URL))
                .andRespond(withSuccess("{\"access_token\":\"cached-tok\",\"expires_in\":3600}", MediaType.APPLICATION_JSON));
        server.expect(twice(), requestTo(SEARCH_URL))
                .andRespond(withSuccess("{\"searchResult\":{\"items\":[]}}", MediaType.APPLICATION_JSON));

        AmazonProductProvider provider = new AmazonProductProvider(
                restClient, new ObjectMapper(), true, "cred-id", "cred-secret", "tag-21", TOKEN_URL, SEARCH_URL, 60L);

        long start = System.currentTimeMillis();
        provider.searchProducts("Pixel 9");
        provider.searchProducts("Pixel 8");
        long elapsed = System.currentTimeMillis() - start;

        assertThat(elapsed).isGreaterThanOrEqualTo(45L);
        server.verify();
    }
}
