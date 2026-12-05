package dev.pi.api.storage;

import dev.pi.api.PiResult;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

public interface Storage {

    StorageNamespace namespace(String moduleId);

    CompletableFuture<Void> migrate(StorageNamespace namespace);

    interface StorageNamespace {

        String table(String name);

        CompletableFuture<Integer> execute(String sql, Object... params);

        CompletableFuture<List<Row>> query(String sql, Object... params);

        CompletableFuture<Long> insert(String sql, Object... params);

        CompletableFuture<PiResult<Void>> transaction(Consumer<Transaction> work);
    }

    interface Transaction {

        int execute(String sql, Object... params);

        long insert(String sql, Object... params);

        List<Row> query(String sql, Object... params);
    }

    interface Row {

        String getString(String column);

        int getInt(String column);

        long getLong(String column);

        boolean getBoolean(String column);

        Optional<String> getStringOpt(String column);
    }
}