package io.github.khys.favnavi;

/**
 * Paging plan for car list screens.
 *
 * Car App Library allows at most ONE action with a custom title in a
 * ListTemplate action strip (more throws IllegalArgumentException at
 * template build time). Paging therefore lives in list rows
 * (前へ / 次へ) and the action strip keeps a single custom-title
 * action. When paging is needed, two row slots are reserved for the
 * paging rows so the total row count stays within the host limit.
 */
public final class CarPaging {
    /** Custom-title actions allowed in a ListTemplate action strip. */
    public static final int MAX_CUSTOM_TITLE_ACTIONS = 1;

    public final int pageSize;
    public final int pageCount;
    public final int safePage;
    public final int from;
    public final int to;
    public final boolean hasPrev;
    public final boolean hasNext;

    private CarPaging(int pageSize, int pageCount, int safePage,
                      int from, int to) {
        this.pageSize = pageSize;
        this.pageCount = pageCount;
        this.safePage = safePage;
        this.from = from;
        this.to = to;
        this.hasPrev = safePage > 0;
        this.hasNext = safePage + 1 < pageCount;
    }

    public static CarPaging plan(int total, int limit, int page) {
        int safeLimit = Math.max(1, limit);
        int pageSize = total <= safeLimit
                ? safeLimit
                : Math.max(1, safeLimit - 2);
        int pageCount = Math.max(1, (total + pageSize - 1) / pageSize);
        int safePage = Math.min(Math.max(0, page), pageCount - 1);
        int from = safePage * pageSize;
        int to = Math.min(from + pageSize, total);
        return new CarPaging(pageSize, pageCount, safePage, from, to);
    }

    /** Content rows + paging rows shown on the safe page. */
    public int rowCount() {
        return (to - from) + (hasPrev ? 1 : 0) + (hasNext ? 1 : 0);
    }
}
