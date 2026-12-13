# Private document storage (SMW-91)

A shared service for files that must **never** be public, like vendor proof PDFs (business registration,
ID scans). It lives in `com.startmywedding.common.storage`, next to the public image storage.

## The rule

**Private documents never go through the public `FileStorageService`.** Use `PrivateDocumentStorage`.

## Why private and public are separate

| | Public (`FileStorageService`, SMW-82) | Private (`PrivateDocumentStorage`, SMW-91) |
|---|---|---|
| For | Gallery, vendor and profile images | Proof PDFs and other sensitive documents |
| URL | Yes: `/api/v1/dev-files/...` in dev, presigned S3 link in prod | **Never** |
| Who can see it | Anyone with the URL | Only code that has checked who is asking (e.g. an admin endpoint) |

A URL gets copied, logged, cached and forwarded, and anyone who has it can open the file. A proof PDF can
contain addresses, ID numbers and signatures, so it gets no URL at all. Its bytes leave the server only
through an endpoint that checks the user first.

## How to use it

Inject the interface, never `LocalPrivateDocumentStorage`:

| Method | What it does |
|---|---|
| `String save(InputStream content, String contentType, String originalFileName)` | Saves the file, returns the key to store in your table. **You** close the stream. |
| `String save(byte[] content, String contentType, String originalFileName)` | The same for bytes you already have |
| `StoredDocument load(String key)` | `StoredDocument(Resource content, String contentType, long size, String originalFileName)` |
| `void delete(String key)` | Deletes the file. No error if it's already gone |

The service does **not** check file type or size. Your module does that first, e.g. "PDF by magic bytes,
max 10MB", and throws `BadRequestException` or `FileTooLargeException` (413 `FILE_TOO_LARGE`).

### Saving and deleting (e.g. SN's proof adapter, SMW-96 part 2)

```java
@Component
public class PrivateProofStorage implements ApplicationProofStorage {

    private final PrivateDocumentStorage documents;

    public PrivateProofStorage(PrivateDocumentStorage documents) {
        this.documents = documents;
    }

    @Override
    public String storePrivate(MultipartFile file) {
        // The PDF check already passed, so use our type, not the browser's
        try (InputStream in = file.getInputStream()) {
            return documents.save(in, MediaType.APPLICATION_PDF_VALUE, file.getOriginalFilename());
        } catch (IOException ex) {
            throw new UncheckedIOException("Could not read the uploaded proof", ex);
        }
    }

    @Override
    public void delete(String key) {
        documents.delete(key);
    }
}
```

(Example only. The real adapter is SN's.)

- Store **only the key** in your table (e.g. `vendor_application.proof_document_key`, `VARCHAR(255)`).
- If saving your row fails after the file was saved, call `delete(key)` so no orphan file is left.
- When you delete the row, delete the file afterwards (same as the public storage).

### Streaming a document to an admin

```java
@GetMapping("/api/v1/admin/vendor-applications/{id}/proof")
public ResponseEntity<Resource> proof(@PathVariable Long id) {
    // The key comes from our DB, never from the request
    StoredDocument document = applicationReviewService.loadProof(id);
    String name = document.originalFileName() != null ? document.originalFileName() : "proof.pdf";
    return ResponseEntity.ok()
            .contentType(MediaType.parseMediaType(document.contentType()))
            .contentLength(document.size())
            .header(HttpHeaders.CONTENT_DISPOSITION,
                    ContentDisposition.attachment().filename(name, StandardCharsets.UTF_8).build().toString())
            .header(HttpHeaders.CACHE_CONTROL, "no-store")
            .header("X-Content-Type-Options", "nosniff")
            .body(document.content());
}
```

(Example only. The real endpoint is `AdminVendorApplicationController.proof`, SMW-105. It always sends
`application/pdf`, shows the file inline and uses a generated name instead of the original one.)

- `/api/v1/admin/**` is ADMIN-only in `SecurityConfig`. Any other endpoint must check access itself.
- **Who closes the stream:** returning the `Resource` lets Spring open it, send it in small pieces and
  close it. The whole file is never loaded into memory.
- If you read it yourself, close it:
  ```java
  try (InputStream in = document.content().getInputStream()) {
      // read here
  }
  ```
- Always build `Content-Disposition` with `ContentDisposition`. Never glue the original name into the
  header yourself: it is user input.

## Keys and files on disk

- A key is a bare lowercase UUID, e.g. `3f2a1b4c-9d8e-4f00-8a1b-2c3d4e5f6a7b` (36 characters, far below
  the 255 limit). It never contains the original file name or an extension.
- Each document is two files in the folder:
  - `<uuid>`: the bytes
  - `<uuid>.meta`: content type and original file name (a small properties file)
- The original name is only kept as information. It is never used to build a path.
- If `.meta` is missing, `load` still works: content type `application/octet-stream`, name `null`.

### Path traversal protection

A key like `../../etc/passwd` could escape the folder if it were used as a path. Two checks stop that:

1. Only an exact UUID passes the key check, so `.`, `/`, `\` and `<uuid>.meta` are all refused.
2. The resolved path must still be inside the root folder.

## Errors

| Problem | Exception | Status |
|---|---|---|
| Unknown key | `ResourceNotFoundException("Document not found")` | 404 |
| Malformed key (not a UUID, `../x`, `<uuid>.meta`) | `IllegalArgumentException` | 500: keys come from our DB, so it's a bug |
| Folder can't be created, disk error | `UncheckedIOException` (the log names the folder) | 500 |

## Configuration

| Property | Default | `.env` |
|---|---|---|
| `app.private-documents.root-dir` | `private-documents` | `PRIVATE_DOCUMENTS_DIR` (optional, commented in `.env.example`) |

- The path is relative to where you run the app: running from the repo root uses `private-documents/`,
  running from `backend/` uses `backend/private-documents/`. Both are git-ignored and in `backend/.dockerignore`.
- The full path is logged once at startup (`Private documents folder: ...`). If a document gives 404, check
  that the app was started from the same folder as when it was saved.
- The folder is created on the **first save**, not at startup.
- **Docker Compose** keeps the files in the named volume `private-documents`, mounted at
  `/app/private-documents`. The `Dockerfile` creates that folder for the `spring` user, so a new volume is
  writable. Rebuilding the container keeps the files; `docker compose down -v` deletes them. Files in your
  local `backend/private-documents` folder are not in the volume.
- **Overlap rule:** the app refuses to start if the private folder is the same as, inside, or contains the
  public uploads folder (`app.storage.local.root-dir`). In dev the uploads folder is served publicly, so an
  overlap would make private files public.
- No controller or resource handler serves this folder. `PrivateDocumentsNotServedTest` proves it: guessed
  URLs never return 200 or the bytes, even for an admin.

## Open items (LP's decision)

- **Prod:** where private documents live in prod (local disk or a private S3 location) is still open.
  `application-prod.properties` doesn't set anything for it yet.

## Testing your module

- Unit tests: mock `PrivateDocumentStorage` (`mock(PrivateDocumentStorage.class)`).
- If you need real files, use `new LocalPrivateDocumentStorage(tempDir)` with JUnit's `@TempDir`. Never
  use the real `private-documents` folder in tests.
- Examples: `LocalPrivateDocumentStorageTest`, `PrivateDocumentConfigTest`, `PrivateDocumentsNotServedTest`
  in `backend/src/test/java/com/startmywedding/common/storage/`.
