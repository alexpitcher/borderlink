package io.github.alexpitcher.borderlink.api;

import java.util.List;

/**
 * What {@link BorderLinkApi#requestApprovals} did (ADR 0016). Never assume the whole route was asked: check {@link #complete()}.
 *
 * @param changed    records created or reopened
 * @param unknown    requested countries BorderLink does not know
 * @param notStored  known countries that got no record (the approval store is full, or the service id is invalid)
 */
public record ApiApprovalRequest(int changed, List<String> unknown, List<String> notStored) {
    public ApiApprovalRequest {
        unknown = List.copyOf(unknown);
        notStored = List.copyOf(notStored);
    }

    /** True only when every requested country now has a record. Otherwise the service is not fully asked and must not run internationally. */
    public boolean complete() { return unknown.isEmpty() && notStored.isEmpty(); }
}
