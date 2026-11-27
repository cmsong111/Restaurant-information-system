package org.example.data.repository.remote_repository;

import okhttp3.HttpUrl;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class RetrofitProviderTest {
    @Test
    void storeSearchBuildsARequestWithTheKoreanSearchTerm() {
        HttpUrl url = RetrofitProvider.INSTANCE.getStoreRetrofit()
                .getStoreList(null, null, "한식", null)
                .request()
                .url();

        assertEquals("/store", url.encodedPath());
        assertEquals("한식", url.queryParameter("name"));
        assertNull(url.queryParameter("latitude"));
        assertNull(url.queryParameter("longitude"));
    }
}
