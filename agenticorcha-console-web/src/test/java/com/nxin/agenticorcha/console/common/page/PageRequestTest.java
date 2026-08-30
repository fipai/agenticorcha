package com.nxin.agenticorcha.console.common.page;

import com.nxin.agenticorcha.console.common.error.BizException;
import com.nxin.agenticorcha.console.common.error.ErrorCode;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Sort;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PageRequestTest {

    private static final Validator VALIDATOR =
            Validation.buildDefaultValidatorFactory().getValidator();

    @Test
    void defaultsAreOneBasedPageAndTwentyPageSize() {
        PageRequest req = new PageRequest();
        assertThat(req.page()).isEqualTo(1);
        assertThat(req.pageSize()).isEqualTo(20);
    }

    @Test
    void nullPageAndPageSizeAreReplacedByDefaults() {
        PageRequest req = new PageRequest(null, null);
        assertThat(req.page()).isEqualTo(1);
        assertThat(req.pageSize()).isEqualTo(20);
    }

    @Test
    void pageZeroViolatesBeanValidation() {
        PageRequest req = new PageRequest(0, 20);
        Set<ConstraintViolation<PageRequest>> violations = VALIDATOR.validate(req);
        assertThat(violations).isNotEmpty();
        assertThat(violations.iterator().next().getPropertyPath().toString()).isEqualTo("page");
    }

    @Test
    void pageSizeAboveOneHundredViolatesBeanValidation() {
        PageRequest req = new PageRequest(1, 200);
        Set<ConstraintViolation<PageRequest>> violations = VALIDATOR.validate(req);
        assertThat(violations).isNotEmpty();
    }

    @Test
    void pageSizeZeroViolatesBeanValidation() {
        PageRequest req = new PageRequest(1, 0);
        Set<ConstraintViolation<PageRequest>> violations = VALIDATOR.validate(req);
        assertThat(violations).isNotEmpty();
    }

    @Test
    void sortByNotInWhitelistThrowsBizException() {
        PageRequest req = new PageRequest(1, 20, "evilField", "asc");
        assertThatThrownBy(() -> req.toSort(Set.of("name", "createdAt")))
                .isInstanceOf(BizException.class)
                .extracting("code").isEqualTo(ErrorCode.VALIDATION_ERROR);
    }

    @Test
    void sortByInWhitelistProducesSort() {
        PageRequest req = new PageRequest(1, 20, "name", "asc");
        Sort sort = req.toSort(Set.of("name", "createdAt"));
        assertThat(sort.isSorted()).isTrue();
        assertThat(sort.getOrderFor("name").getDirection()).isEqualTo(Sort.Direction.ASC);
    }

    @Test
    void sortOrderDescProducesDescendingSort() {
        PageRequest req = new PageRequest(1, 20, "createdAt", "DESC");
        Sort sort = req.toSort(Set.of("createdAt"));
        assertThat(sort.getOrderFor("createdAt").getDirection())
                .isEqualTo(Sort.Direction.DESC);
    }

    @Test
    void sortOrderCaseInsensitive() {
        PageRequest req = new PageRequest(1, 20, "name", "DeSc");
        Sort sort = req.toSort(Set.of("name"));
        assertThat(sort.getOrderFor("name").getDirection())
                .isEqualTo(Sort.Direction.DESC);
    }

    @Test
    void invalidSortOrderThrowsBizException() {
        PageRequest req = new PageRequest(1, 20, "name", "sideways");
        assertThatThrownBy(() -> req.toSort(Set.of("name")))
                .isInstanceOf(BizException.class);
    }

    @Test
    void nullSortByReturnsUnsorted() {
        PageRequest req = new PageRequest(1, 20, null, null);
        assertThat(req.toSort(Set.of("name")).isUnsorted()).isTrue();
    }

    @Test
    void blankSortByReturnsUnsorted() {
        PageRequest req = new PageRequest(1, 20, "  ", null);
        assertThat(req.toSort(Set.of("name")).isUnsorted()).isTrue();
    }
}