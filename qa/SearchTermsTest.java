import ph.edu.openshelf.data.CatalogPolicy;

public class SearchTermsTest {
    private static void check(String query, String text, boolean expected) {
        if (CatalogPolicy.searchTermsMatch(query, text) != expected)
            throw new AssertionError(query);
    }
    public static void main(String[] args) {
        check("DICKENS cities", "A Tale of Two Cities, Charles Dickens", true);
        check(" drac ", "Dracula, Bram Stoker", true);
        check("python nonexistent", "Think Python", false);
        check("...", "Think Python", false);
        check("science fic", "Science Fiction", true);
        System.out.println("5 catalog matching tests passed.");
    }
}
