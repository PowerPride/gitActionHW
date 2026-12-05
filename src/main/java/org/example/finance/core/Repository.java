package org.example.finance.core;

import java.io.IOException;
import java.util.Map;

public interface Repository {
    record Data(Map<String, String> users, Map<String, Wallet.Snapshot> wallets) {
        public Data {
            users = Map.copyOf(users);
            wallets = Map.copyOf(wallets);
        }
    }

    Data load() throws IOException;

    void save(Data data) throws IOException;
}