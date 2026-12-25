package letrain.mvp.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

class GameSaveServiceTest {

    @TempDir
    Path directory;

    @Test
    @DisplayName("Saving twice to the same file replaces the world and its seed")
    void should_LoadLatestSeed_When_SaveIsReplaced() throws IOException {
        GameSaveService service = new GameSaveService();
        Path target = directory.resolve("game.json");

        assertTrue(service.save(new Model(1234), target.toFile()));
        assertEquals(1234, service.load(target.toFile()).orElseThrow().getSeed());

        assertTrue(service.save(new Model(5678), target.toFile()));
        assertEquals(5678, service.load(target.toFile()).orElseThrow().getSeed());
        assertOnlySaveRemains(target);
    }

    @Test
    @DisplayName("A partial write preserves the previous save and leaves no temporary file")
    void should_PreserveSave_When_SerializationFailsMidWrite() throws IOException {
        GameSaveService service = new GameSaveService();
        Path target = directory.resolve("game.json");
        assertTrue(service.save(new Model(1234), target.toFile()));
        String original = Files.readString(target);
        ObjectMapper mapper = mock(ObjectMapper.class);
        JsonNode tree = JsonNodeFactory.instance.objectNode().put("seed", 5678);
        IOException failure = new IOException("Simulated disk full");
        doAnswer(invocation -> {
            File output = invocation.getArgument(0);
            Files.writeString(output.toPath(), "{\"seed\":");
            throw failure;
        }).when(mapper).writeValue(any(File.class), same(tree));

        IOException thrown = assertThrows(IOException.class,
                () -> GameSaveService.writeAtomically(target, mapper, tree));

        assertSame(failure, thrown);
        assertEquals(original, Files.readString(target));
        assertEquals(1234, service.load(target.toFile()).orElseThrow().getSeed());
        assertOnlySaveRemains(target);
    }

    @Test
    @DisplayName("An existing directory cannot be replaced by a save")
    void should_RemoveTemporaryFile_When_MoveFails() throws IOException {
        Path target = Files.createDirectory(directory.resolve("game.json"));
        GameSaveService service = new GameSaveService();

        assertFalse(service.save(new Model(1), target.toFile()));

        assertTrue(Files.isDirectory(target));
        assertOnlySaveRemains(target);
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    @DisplayName("Saving through a symbolic link keeps the link and replaces its target")
    void should_KeepLink_When_ReplacingSave() throws IOException {
        GameSaveService service = new GameSaveService();
        Path target = Files.createFile(directory.resolve("game.json"));
        Path link =
                Files.createSymbolicLink(directory.resolve("latest.json"), target.getFileName());

        assertTrue(service.save(new Model(42), link.toFile()));

        assertTrue(Files.isSymbolicLink(link));
        assertEquals(42, service.load(target.toFile()).orElseThrow().getSeed());
    }

    private void assertOnlySaveRemains(Path target) throws IOException {
        try (Stream<Path> entries = Files.list(directory)) {
            assertEquals(List.of(target), entries.toList());
        }
    }
}
