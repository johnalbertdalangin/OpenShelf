import java.util.Set;
import ph.edu.openshelf.data.CatalogPolicy;

public class CatalogPolicyTest {
    static void expect(boolean condition) {
        if (!condition) throw new AssertionError("Catalog decision differed from expectation");
    }
    public static void main(String[] args) {
        Set<String> hosts = Set.of("archive.org");
        expect(CatalogPolicy.trustedUrl("https://archive.org/download/42", hosts));
        expect(CatalogPolicy.trustedUrl("https://ARCHIVE.ORG:443/download/42", hosts));
        expect(!CatalogPolicy.trustedUrl("http://archive.org/download/42", hosts));
        expect(!CatalogPolicy.trustedUrl("https://archive.org.example.com/book", hosts));
        expect(!CatalogPolicy.trustedUrl("https://account@archive.org/book", hosts));
        expect(!CatalogPolicy.trustedUrl("https://archive.org:8000/book", hosts));
        expect(!CatalogPolicy.trustedUrl("bad value", hosts));
        expect(CatalogPolicy.recognizedLicense("https://creativecommons.org/licenses/by-nc-sa/4.0/"));
        expect(CatalogPolicy.recognizedLicense("https://creativecommons.org/publicdomain/zero/1.0/"));
        expect(!CatalogPolicy.recognizedLicense("unknown"));
        expect(!CatalogPolicy.recognizedLicense("https://creativecommons.org.example.com/licenses/by/4.0/"));
        System.out.println("11 catalog policy tests passed.");
    }
}
