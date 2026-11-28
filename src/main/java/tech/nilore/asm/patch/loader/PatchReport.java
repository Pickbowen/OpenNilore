package tech.nilore.asm.patch.loader;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Outcome of applying one patch class to one target class. */
public final class PatchReport {
    private final List<String> applied = new ArrayList<>();
    private final List<String> skipped = new ArrayList<>();

    void recordApplied(String entry) {
        applied.add(entry);
    }

    void recordSkipped(String entry) {
        skipped.add(entry);
    }

    public List<String> applied() {
        return Collections.unmodifiableList(applied);
    }

    public List<String> skipped() {
        return Collections.unmodifiableList(skipped);
    }

    public boolean isClean() {
        return skipped.isEmpty() && !applied.isEmpty();
    }
}
