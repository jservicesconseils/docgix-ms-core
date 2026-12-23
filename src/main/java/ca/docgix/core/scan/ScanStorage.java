package ca.docgix.core.scan;

/** Où sont gardées les copies numérisées. Les clés sont fabriquées par le service, jamais par l'appelant. */
public interface ScanStorage {

    void save(String key, byte[] content);

    byte[] read(String key);

    void delete(String key);
}
