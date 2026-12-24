package com.thali.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Reviews are public, so only a short form of the name may leave the server. */
class ReviewMapperTest {

    @ParameterizedTest
    @CsvSource({"Asha Kulkarni, Asha K.", "Asha Rao Kulkarni, Asha K.", "Asha, Asha", "'  Asha   Rao ', Asha R."})
    void surnamesAreShortenedToOneLetter(String fullName, String expected) {
        assertThat(ReviewMapper.publicName(fullName)).isEqualTo(expected);
    }
}
