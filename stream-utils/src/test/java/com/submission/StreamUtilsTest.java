package com.submission;

import java.io.Serializable;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

public class StreamUtilsTest 
{
    private StreamUtils streamUtils;

    @BeforeEach
    public void setUp() {
        streamUtils = new StreamUtils();
    }

    @Test
    @DisplayName("Should return duplicates in the order of their first occurrence")
    public void testReturnOrder() {
        Stream<String> stream = Stream.of("b", "a", "c", "c", "e", "a", "c", "d", "c", "d");
        List<String> result = streamUtils.findDuplicates(stream).toList();

        assertEquals(List.of("a","c","d"), result);
    }

    @Test
    @DisplayName("Should return empty stream when no duplicates exist")
    public void testUniqueStream() {
        Stream<String> stream = Stream.of("a", "b", "c");
        List<String> result = streamUtils.findDuplicates(stream).toList();

        assertTrue(result.isEmpty(), "Expected an empty stream as there are no duplicates");
    }

    @Test
    @DisplayName("Should return duplicates of different Serializable types")
    public void testMultipleTypes() {
        Stream<Serializable> stream = Stream.of( 1, "a", "b", "a", 1, "a");
        List<Serializable> result = streamUtils.findDuplicates(stream).toList();

        assertEquals(List.<Serializable>of(1,"a"), result);
    }

    @Test
    @DisplayName("Should correctly identify and return null as duplicates")
    public void testContainsNull() {
        Stream<String> stream = Stream.of(null, null);
        List<String> result = streamUtils.findDuplicates(stream).toList();

        assertNull(result.getFirst(), "The result should contain the null element");
    }

    @Test
    @DisplayName("Should throw a NullPointerException for a null input stream")
    public void testNullStream() {
        Stream<Serializable> stream = null;
        
        assertThrows(NullPointerException.class, () -> {
            streamUtils.findDuplicates(stream);
        });
    }

    @Test
    @DisplayName("Should return an empty stream when input stream is empty")
    public void testEmptyStream() {
        Stream<String> stream = Stream.empty();
        List<String> result = streamUtils.findDuplicates(stream).toList();

        assertTrue(result.isEmpty(), "Expected an empty stream as there are no elements");
    }

    @Test
    @DisplayName("Should throw an IllegalArgumentException for parallel streams")
    public void testParallelStream() {
        Stream<String> stream = Stream.of("a", "b", "c", "b", "a").parallel();
        
        assertThrows(IllegalArgumentException.class, () -> {
            streamUtils.findDuplicates(stream);
        }, "Expected an IllegalArgumentException to be thrown when a parallel stream is provided");
    }
}
