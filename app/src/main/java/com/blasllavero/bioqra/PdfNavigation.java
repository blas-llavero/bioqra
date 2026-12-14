package com.blasllavero.bioqra;

/** UI-thread state. Only a successful render can change the visible page. */
final class PdfNavigation {
    private int current;
    private int count;
    private boolean loading;

    int current() { return current; }
    boolean previousEnabled() { return !loading && current > 0; }
    boolean nextEnabled() { return !loading && current + 1 < count; }

    boolean begin(int index) {
        if (loading || index < 0 || (count == 0 ? index != 0 : index >= count)) return false;
        loading = true;
        return true;
    }

    void finish(int index, int pages, Exception failure) {
        loading = false;
        if (failure == null) {
            current = index;
            count = pages;
        }
    }
}
