package com.submission;
import java.io.Serializable;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;

public final class StreamUtils {
    
    /**
     * Finds the duplicate elements of a stream, maintaining the chronological order of their first appearance.
     * <p>
     * <b>Assumptions:</b>
     * <ul>
     * <li> The method maintains an internal state of all unique elements seen.
     * The number of unique elements in the stream must fit within the memory.</li>
     * <li> Elements of type {@code T} must implement {@code equals()} and {@code hashCode()}
     *  to guarantee duplicate detection.</li>
     * <li> To guarantee chronological ordering, the input stream must be sequential.</li>
     * </ul>
     * @param <T>   The type of elements in the stream, must implement {@link Serializable}.
     *              Elements are permitted to be {@code null}.
     * @param list  The sequential stream to be evaluated for duplicates.
     * @return      A new, ordered stream containing only the duplicate elements.
     * @throws NullPointerException if the input stream is {@code null}.
     * @throws IllegalArgumentException if the input stream is parallel.
     */
    <T extends Serializable> Stream<T> findDuplicates(Stream<T> list) {
        Objects.requireNonNull(list, "The input stream cannot be null.");

        if (list.isParallel()) {
            throw new IllegalArgumentException(
                "The method guarantees chronological order and cannot be run in parallel. " +
                "Please use .sequential().");
        }
        
        Map<T, Boolean> seen = new LinkedHashMap<>();

        list.forEach(item -> 
            seen.put(item, seen.containsKey(item)));

        return seen.entrySet().stream()
            .filter(Map.Entry::getValue)
            .map(Map.Entry::getKey);
    }
}