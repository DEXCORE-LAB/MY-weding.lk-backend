# File storage guide (SMW-82)

One shared service stores uploaded images for every module (vendor images, gallery, profile photos).
It lives in `com.startmywedding.common.storage`. Don't write your own upload code.
Private documents (e.g. vendor proof PDFs) never go through this service: see [private-document-storage.md](private-document-storage.md).

## The one rule: store the KEY, never the URL

- `upload(...)` returns a **key** like `gallery/3f2a1b4c-....jpg`. Save that string in your entity/document.
- `getUrl(key)` turns it into a URL the browser can load. Call it **every time you build a response DTO**.
- Never store the URL. In prod it is a presigned S3 link that **expires after 60 minutes**.

## How to use it

```java
@Service
@RequiredArgsConstructor
public class GalleryService {

    private final FileStorageService fileStorageService;   // inject the interface, not a class
    private final GalleryPhotoRepository repository;

    public GalleryPhotoResponse addPhoto(MultipartFile file, Long coupleId) {
        // Throws BadRequestException (400) if the file is empty, too big or not an allowed image
        String key = fileStorageService.upload(file, "gallery");
        GalleryPhoto photo = repository.save(new GalleryPhoto(coupleId, key));   // only the key
        return toResponse(photo);
    }

    public void deletePhoto(GalleryPhoto photo) {
        repository.delete(photo);
        fileStorageService.delete(photo.getImageKey());   // no error if it's already gone
    }

    private GalleryPhotoResponse toResponse(GalleryPhoto photo) {
        // A fresh URL each time
        return new GalleryPhotoResponse(photo.getId(), fileStorageService.getUrl(photo.getImageKey()));
    }
}
```

(Example only. `GalleryPhoto` and friends don't exist yet.)

Controller side: take the file with `@RequestParam("file") MultipartFile file` on a
`consumes = MediaType.MULTIPART_FORM_DATA_VALUE` endpoint. Keep the controller thin and let the service call storage.

### Folder names

- You choose the folder in code. Use lowercase letters, digits, `-` and `/` only, e.g. `gallery`,
  `vendors/12/images`, `profile-photos`. Never build it from user input.
- A bad folder or a bad key throws `IllegalArgumentException`. That means there's a bug in our code, so it's a 500.
- The user's original file name is **never** used. The name is a random UUID and the extension
  comes from the real file content.

## What is allowed

| Setting | Value | Property |
|---|---|---|
| File types | JPEG, PNG, WebP | `app.storage.allowed-types=jpeg,png,webp` |
| Max per file | 5MB | `app.storage.max-file-size` and `spring.servlet.multipart.max-file-size` |
| Max per request | 20MB (e.g. several photos at once) | `spring.servlet.multipart.max-request-size` |
| URL expiry (S3) | 60 minutes | `app.storage.s3.url-expiry` |

The type is checked from the file's first bytes ("magic bytes"). A text file renamed to `photo.jpg` is
rejected, and so is a file the browser *says* is `image/jpeg`.

Errors your endpoint returns automatically (via `GlobalExceptionHandler`, no extra code):

| Problem | Status | Message |
|---|---|---|
| Empty / wrong type / over `app.storage.max-file-size` | 400 | e.g. "Only JPEG, PNG or WebP images are allowed" |
| Over the multipart limits (Tomcat stops it before your code) | 413 | "File is too large" |
| Broken upload (cut off, bad body) | 400 | "Invalid file upload" |

## Dev vs prod

| | Dev (default) | Prod |
|---|---|---|
| `app.storage.type` | `local` | `s3` (set in `application-prod.properties`) |
| Where files go | `uploads/` folder next to where you run the app (git-ignored) | Private S3 bucket |
| `getUrl` returns | `http://localhost:8080/api/v1/dev-files/<key>` | Presigned S3 URL, valid 60 min |
| AWS keys needed | No | Yes |

- In dev, `/api/v1/dev-files/**` is public for GET so `<img>` tags work. It only exists when
  `app.storage.type=local`. In prod that path returns 404, and the app **refuses to start** if someone
  sets `local` with the `prod` profile.
- Running from the repo root puts files in `uploads/`. Running from `backend/` puts them in `backend/uploads/`.
  Both are git-ignored. Delete the folder whenever you like.
- In Docker Compose the files stay inside the container and are lost when it's rebuilt. That's fine for dev.

## Configuration (.env)

Only needed for S3. Dev works with these left empty:

```
# STORAGE_TYPE=local         # set to s3 to try the real bucket locally
AWS_REGION=
AWS_S3_BUCKET=
AWS_ACCESS_KEY_ID=
AWS_SECRET_ACCESS_KEY=
```

- Spring reads `.env` into its **properties**. It does **not** turn them into real environment variables,
  so the AWS SDK's usual lookup wouldn't find them. That's why `S3StorageConfig` passes the keys in
  from the properties.
- If S3 is on and a value is missing, startup stops with e.g.
  "S3 storage is not configured. Add AWS_ACCESS_KEY_ID to your .env file." Values are never logged.
- Never commit `.env` or paste keys in chat, PRs or Jira.

## Testing your module

- Unit tests: mock `FileStorageService` (`mock(FileStorageService.class)`). No files or AWS needed.
- Never call the real bucket from tests in `src/test` that are committed.
- Examples of storage tests: `backend/src/test/java/com/startmywedding/common/storage/`.
