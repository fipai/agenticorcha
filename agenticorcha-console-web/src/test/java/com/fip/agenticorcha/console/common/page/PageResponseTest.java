package com.nxin.agenticorcha.console.common.page;

import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PageResponseTest {

    @Test
    void ofConvertsZeroBasedPageToOneBased() {
        // Spring Page is 0-based (page=0). of() returns 1-based.
        Page<String> springPage = new PageImpl<>(List.of("a", "b", "c"),
                PageRequest.of(0, 3), 25);
        PageResponse<String> resp = PageResponse.of(springPage);
        assertThat(resp.page()).isEqualTo(1);
        assertThat(resp.pageSize()).isEqualTo(3);
        assertThat(resp.items()).containsExactly("a", "b", "c");
        assertThat(resp.total()).isEqualTo(25);
        assertThat(resp.totalPages()).isEqualTo(9);
        assertThat(resp.hasNext()).isTrue();
    }

    @Test
    void lastPageReportsNoNext() {
        Page<String> springPage = new PageImpl<>(List.of("y"),
                PageRequest.of(8, 3), 25);
        PageResponse<String> resp = PageResponse.of(springPage);
        assertThat(resp.page()).isEqualTo(9);
        assertThat(resp.totalPages()).isEqualTo(9);
        assertThat(resp.hasNext()).isFalse();
    }

    @Test
    void emptyPageReportsZeroTotalAndNoNext() {
        Page<String> springPage = new PageImpl<>(List.of(),
                PageRequest.of(0, 20), 0);
        PageResponse<String> resp = PageResponse.of(springPage);
        assertThat(resp.total()).isZero();
        assertThat(resp.totalPages()).isZero();
        assertThat(resp.hasNext()).isFalse();
    }

    @Test
    void factoryOfCalculatesTotalPagesFromInputs() {
        PageResponse<String> resp = PageResponse.of(List.of("x", "y"), 5, 2, 3);
        assertThat(resp.page()).isEqualTo(2);
        assertThat(resp.pageSize()).isEqualTo(3);
        assertThat(resp.total()).isEqualTo(5);
        assertThat(resp.totalPages()).isEqualTo(2);
        assertThat(resp.hasNext()).isFalse();
    }
}