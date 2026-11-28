"""Read-only smoke checks for the upstream services used by OpenShelf."""
import concurrent.futures
import json
import sys
import urllib.request


def gutendex():
    with urllib.request.urlopen("https://gutendex.com/books/?search=Pride%20and%20Prejudice", timeout=8) as stream:
        books = json.load(stream)["results"]
    return any(b["id"] == 1342 and b["formats"].get("application/epub+zip") for b in books)


def archive():
    url = "https://archive.org/advancedsearch.php?q=mediatype%3Atexts%20AND%20licenseurl%3A%2A&fl[]=identifier&rows=1&output=json"
    with urllib.request.urlopen(url, timeout=8) as stream:
        return bool(json.load(stream)["response"]["docs"][0]["identifier"])


def publisher():
    url = "https://greenteapress.com/thinkpython2/thinkpython2.pdf"
    with urllib.request.urlopen(url, timeout=8) as stream:
        return stream.read(5) == b"%PDF-"


if __name__ == "__main__":
    failed = False
    with concurrent.futures.ThreadPoolExecutor(max_workers=3) as pool:
        pending = {pool.submit(check): check.__name__ for check in (gutendex, archive, publisher)}
        for future in concurrent.futures.as_completed(pending):
            try:
                if not future.result():
                    raise ValueError("unexpected catalog response")
                print(pending[future], "PASS")
            except Exception as exc:
                print(pending[future], str(exc))
                failed = True
    sys.exit(int(failed))
