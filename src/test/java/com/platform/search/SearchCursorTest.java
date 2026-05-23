package com.platform.search;

import com.platform.search.dto.SearchCursor;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SearchCursorTest {

    @Test
    void encodeDecodeRoundTrip() {
        UUID id = UUID.randomUUID();
        OffsetDateTime ts = OffsetDateTime.of(2024, 6, 1, 12, 0, 0, 0, ZoneOffset.UTC);

        SearchCursor original = new SearchCursor(id, ts);
        SearchCursor decoded  = SearchCursor.decode(original.encode());

        assertThat(decoded.profileId()).isEqualTo(id);
        assertThat(decoded.createdAt()).isEqualTo(ts);
    }

    @Test
    void encode_isUrlSafe() {
        SearchCursor cursor = new SearchCursor(UUID.randomUUID(),
                OffsetDateTime.now(ZoneOffset.UTC));
        String encoded = cursor.encode();
        assertThat(encoded).doesNotContain("+", "/", "=");
    }

    @Test
    void decode_throwsOnGarbage() {
        assertThatThrownBy(() -> SearchCursor.decode("not-a-cursor"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
