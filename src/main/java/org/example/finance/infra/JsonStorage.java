package org.example.finance.infra;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Map;
import org.example.finance.core.Repository;
import org.example.finance.core.Wallet;

public final class JsonStorage implements Repository {
    private final Path file;
    private final ObjectMapper mapper = JsonMapper.builder()
            .addModule(new JavaTimeModule())
            .enable(SerializationFeature.INDENT_OUTPUT)
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .enable(DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES)
            .enable(DeserializationFeature.FAIL_ON_NULL_CREATOR_PROPERTIES)
            .enable(DeserializationFeature.FAIL_ON_NUMBERS_FOR_ENUMS)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .build();

    public JsonStorage(Path file) {
        this.file = file.toAbsolutePath().normalize();
    }

    @Override
    public Data load() throws IOException {
        try {
            return read(file, Data.class);
        } catch (NoSuchFileException e) {
            return new Data(Map.of(), Map.of());
        }
    }

    @Override
    public void save(Data data) throws IOException {
        write(file, data);
    }

    public void exportWallet(Path target, Wallet wallet) throws IOException {
        write(reportPath(target), wallet.snapshot());
    }

    public Wallet importWallet(Path source) throws IOException {
        Wallet.Snapshot snapshot = read(reportPath(source), Wallet.Snapshot.class);
        return Wallet.restore(snapshot);
    }

    public void exportSummary(Path target, String summary) throws IOException {
        writeFile(reportPath(target), temporary -> Files.writeString(temporary, summary));
    }

    private Path reportPath(Path path) throws IOException {
        Path absolute = path.toAbsolutePath().normalize();
        if (absolute.equals(file)
                || (Files.exists(absolute) && Files.exists(file) && Files.isSameFile(absolute, file))) {
            throw new IllegalArgumentException("Укажи путь к отчёту, отличный от файла приложения");
        }
        return absolute;
    }

    private <T> T read(Path source, Class<T> type) throws IOException {
        try (var reader = Files.newBufferedReader(source)) {
            T value = mapper.readValue(reader, type);
            if (value == null) {
                throw new IOException("Файл пуст " + source);
            }
            return value;
        } catch (JsonProcessingException e) {
            throw new IOException("Не удалось прочитать JSON " + source, e);
        }
    }

    private void write(Path target, Object value) throws IOException {
        writeFile(target, temporary -> {
            try (var writer = Files.newBufferedWriter(temporary)) {
                mapper.writeValue(writer, value);
            } catch (JsonProcessingException e) {
                throw new IOException("Не удалось записать JSON " + target, e);
            }
        });
    }

    private void writeFile(Path target, FileWriter writer) throws IOException {
        Path directory = target.getParent();
        Files.createDirectories(directory);
        Path temporary = Files.createTempFile(directory, "finance-", ".tmp");
        try {
            writer.write(temporary);
            try {
                Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    @FunctionalInterface
    private interface FileWriter {
        void write(Path temporary) throws IOException;
    }
}