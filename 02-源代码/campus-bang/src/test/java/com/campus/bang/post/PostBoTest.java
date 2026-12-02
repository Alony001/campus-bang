package com.campus.bang.post;

import com.campus.bang.post.dto.PostBo;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class PostBoTest {

    private static ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void openValidator() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void closeValidator() {
        factory.close();
    }

    @ParameterizedTest
    @ValueSource(strings = {"lost", "trade", "team", "course", "news"})
    void acceptsExistingFiveBoards(String board) {
        PostBo bo = validPost();
        bo.setBoardCode(board);
        assertTrue(validator.validate(bo).isEmpty());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"invalid", "LOST", " lost", "lost ", "lost\n", "lost|news"})
    void rejectsUnknownOrMalformedBoard(String board) {
        PostBo bo = validPost();
        bo.setBoardCode(board);
        assertTrue(invalidFields(bo).contains("boardCode"));
    }

    @Test
    void enforcesExistingVarcharLengths() {
        PostBo bo = validPost();
        bo.setTitle("题".repeat(100));
        bo.setCategory("类".repeat(32));
        bo.setCoverImage("a".repeat(255));
        assertTrue(validator.validate(bo).isEmpty());

        bo.setTitle("题".repeat(101));
        bo.setCategory("类".repeat(33));
        bo.setCoverImage("a".repeat(256));
        assertEquals(Set.of("title", "category", "coverImage"), invalidFields(bo));
    }

    @ParameterizedTest
    @ValueSource(shorts = {Short.MIN_VALUE, -1, 0})
    void rejectsNonPositiveCapacity(short capacity) {
        PostBo bo = validPost();
        bo.setCapacity(capacity);
        assertTrue(invalidFields(bo).contains("capacity"));
    }

    @ParameterizedTest
    @ValueSource(shorts = {1, 2, 100, Short.MAX_VALUE})
    void doesNotIntroduceUnconfirmedCapacityUpperLimit(short capacity) {
        PostBo bo = validPost();
        bo.setCapacity(capacity);
        assertTrue(validator.validate(bo).isEmpty());
    }

    @Test
    void keepsOptionalFieldsOptional() {
        PostBo bo = validPost();
        assertTrue(validator.validate(bo).isEmpty());
    }

    @Test
    void capsContentAt5000Characters() {
        PostBo bo = validPost();
        bo.setContent("正".repeat(5000));
        assertTrue(validator.validate(bo).isEmpty(), "5000 字应通过");

        bo.setContent("正".repeat(5001));
        assertEquals(Set.of("content"), invalidFields(bo), "超长正文应被拒绝");
    }

    private static PostBo validPost() {
        PostBo bo = new PostBo();
        bo.setBoardCode("team");
        bo.setTitle("活动标题");
        bo.setContent("活动内容");
        return bo;
    }

    private static Set<String> invalidFields(PostBo bo) {
        return validator.validate(bo).stream()
                .map(violation -> violation.getPropertyPath().toString())
                .collect(Collectors.toSet());
    }
}
