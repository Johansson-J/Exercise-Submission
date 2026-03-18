package com.submission;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.OutputStream;
import java.io.Serializable;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;

public final class StreamUtils {

    private static final int CACHE_LIMIT = 10_000;      // Number of objects written before reset()
    private static final int IO_BUFFER_SIZE = 262_144;  // 256 KB buffer for sequential disk writes
    private static final int NUM_PARTITIONS = 512;      // The number of partitions used must be a power of 2

    static { 
        if (Integer.bitCount(NUM_PARTITIONS) != 1) {
            throw new IllegalStateException("NUM_PARTITIONS must be a power of 2"); 
        }
    }

    record IndexedItem<T extends Serializable>(long globalIndex, T item) implements Serializable {}

    /**
     * Finds the duplicate elements of a stream, maintaining the chronological order of their first appearance.
     * The method is designed to handle unbounded streams where memory is limited by using partitions on the disk.
     * <p>
     * <b>Assumptions:</b>
     * <ul>
     * <li> The method maintains an internal state of all unique elements seen.
     * The number of unique elements in a partition must fit within memory. </li>
     * <li> The set of duplicates in the stream must fit within memory. </li>
     * <li> Elements of type {@code T} must implement {@code equals()} and {@code hashCode()}
     *  to guarantee duplicate detection.</li>
     * <li> To guarantee chronological ordering, the input stream must be sequential.</li>
     * </ul>
     * @param <T>   The type of elements in the stream, must implement {@link Serializable}.
     *              Elements are permitted to be {@code null}.
     * @param list  The sequential stream to be evaluated for duplicates.
     * @return      A new, ordered stream containing only the first occurrence of duplicate elements.
     * @throws NullPointerException if the input stream is {@code null}.
     * @throws IllegalArgumentException if the input stream is parallel.
     * @throws UncheckedIOException if the disk is full or partitioning directories cannot be created.
     */
    <T extends Serializable> Stream<T> findDuplicates(Stream<T> list) {
        Objects.requireNonNull(list, "The input stream cannot be null.");

        if (list.isParallel()) {
            throw new IllegalArgumentException(
                "The method guarantees chronological order and cannot be run in parallel. " +
                "Please use .sequential().");
        }

        Path partitionDir;
        
        try {
            partitionDir = Files.createTempDirectory("hash_bin_");
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to create new directory for partitioning.", e);
        }

        try {
            Path[] partitions = initializePartitions(partitionDir);

            scatterToDisk(list, partitions);

            List<IndexedItem<T>> foundDuplicates = processPartitions(partitions);

            return foundDuplicates.stream()
                .sorted(Comparator.comparingLong(IndexedItem::globalIndex))
                .map(IndexedItem::item);
        } finally {
            deleteDirectoryRecursively(partitionDir);
        }
    }


    private Path[] initializePartitions(Path dir) {
        Path[] partitions = new Path[NUM_PARTITIONS];
        
        for (int i = 0; i < NUM_PARTITIONS; i++) {
            partitions[i] = dir.resolve("partition" + i + ".bin");
        }
        return partitions;
    }


    private <T extends Serializable> void scatterToDisk(Stream<T> stream, Path[] partitions) {
        ObjectOutputStream[] streams = new ObjectOutputStream[NUM_PARTITIONS];
        int[] writeCounts = new int[NUM_PARTITIONS];

        try {
            for (int i = 0; i < NUM_PARTITIONS; i++) {
                OutputStream oStream = Files.newOutputStream(partitions[i], StandardOpenOption.CREATE, StandardOpenOption.WRITE);
                BufferedOutputStream bOStream = new BufferedOutputStream(oStream, IO_BUFFER_SIZE);
                streams[i] = new ObjectOutputStream(bOStream);
            }

            long currentIdx = 0;
            Iterator<T> iterator = stream.iterator();

            while (iterator.hasNext()) {
                T item = iterator.next();
                // Assumes reasonably well-distributed hashcode()
                int hash = (Objects.hashCode(item) & Integer.MAX_VALUE);
                int partition = hash & (NUM_PARTITIONS - 1);

                streams[partition].writeObject(new IndexedItem<>(currentIdx++, item));
                writeCounts[partition]++;

                if (writeCounts[partition] >= CACHE_LIMIT) {
                    streams[partition].reset();
                    writeCounts[partition] = 0;
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Failed while scattering stream to disk", e);
        } finally {
            for (ObjectOutputStream oStream : streams) {
                if (oStream != null) {
                    try {
                        oStream.close();
                    } catch (IOException e) {
                        System.err.println("Warning: Failed to close stream: " + e.getMessage());
                    }
                }
            }
        }
    }


    private <T extends Serializable> List<IndexedItem<T>> processPartitions(Path[] partitions) {

        List<IndexedItem<T>> foundDuplicates = new ArrayList<>();

        for (int i = 0; i < NUM_PARTITIONS; i++) {
            if (Files.exists(partitions[i])) {
                // Assumes each partition's unique elements fit in memory
                Map<T, Long> firstSeenIdx = new HashMap<>();

                try (InputStream iStream = Files.newInputStream(partitions[i]);
                    BufferedInputStream bIStream = new BufferedInputStream(iStream, IO_BUFFER_SIZE);
                    ObjectInputStream oIStream = new ObjectInputStream(bIStream)) {

                    while (true) {
                        @SuppressWarnings("unchecked")
                        IndexedItem<T> record = (IndexedItem<T>)oIStream.readObject();
                        T item = record.item();

                        Long existingIdx = firstSeenIdx.putIfAbsent(item, record.globalIndex());

                        // Record only the first duplicate occurrence
                        if (existingIdx != null && existingIdx != -1L) {
                            foundDuplicates.add(new IndexedItem<>(existingIdx, item));
                            firstSeenIdx.put(item, -1L);
                        }
                    }
                } catch (EOFException e) {
                    // Expected behaviour
                } catch (IOException | ClassNotFoundException e) {
                    throw new RuntimeException("Failed processing partition " + i, e);
                }
            }
        }
        return foundDuplicates;
    }


    private void deleteDirectoryRecursively(Path path) {
        if (!Files.exists(path)) {
             return;
        }
        try (Stream<Path> walk = Files.walk(path)) {
            walk.sorted(Comparator.reverseOrder())
            .forEach(p -> {
                try {
                    Files.delete(p);
                } catch (IOException e) {
                    // Ignore cleanup failure
                }
        });
        } catch (IOException e) {
            System.err.println("Warning: Failed to clean up partition directory: " + path);
        }
    }
}