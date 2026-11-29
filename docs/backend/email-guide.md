# Email guide (SMW-73)

One shared service sends HTML emails for every module (verification codes, password reset,
RSVP invitations, contact form...). It lives in `com.startmywedding.common.email`.
Don't write your own mail code.

## How to send an email

```java
@Service
@RequiredArgsConstructor
public class GuestInvitationService {

    private final EmailService emailService;   // inject the interface, not SmtpEmailService

    public void sendInvitation(Guest guest) {
        emailService.send(
                guest.getEmail(),
                "You're invited!",
                "rsvp-invitation",                          // templates/email/rsvp-invitation.html
                Map.of("guestName", guest.getName(), "rsvpLink", link));
    }
}
```

(Example only. `Guest` and the `rsvp-invitation` template don't exist yet.)

- The model is a `Map<String, Object>`. Each key becomes a variable in the template.
- Values are HTML-escaped by `th:text`, so user input (names, messages) is safe.

## It runs in the background (@Async)

`send(...)` returns immediately and the email goes out on the `emailExecutor` thread pool,
so a slow SMTP server never slows down your request.

The catch: **your code can't know if sending failed.** `send` never throws. A failure
(SMTP down, missing template, bad address) is only logged as a warning:

```
WARN  Email 'test-email' to d***@gmail.com failed: MailSendException
```

The address is masked, and the email body, the model values and the exception message are
never logged, because they can contain codes. So:

- Don't tell the user "email sent" as a promise. "If the address is right, you'll get an
  email" is safer.
- For things like verification codes, let the user ask for a new one.

**Self-call trap:** `@Async` only works when `send` is called from *another* bean. Spring
adds the background part through a proxy around `SmtpEmailService`. Calling a method on
`this` skips the proxy and runs synchronously. Just inject `EmailService` like above and
you're fine.

**Queue full:** the pool has 2 threads (up to 4) and a queue of 100. If the queue is full,
the email is sent on the caller's thread instead (`CallerRunsPolicy`). Slower, but nothing
is lost.

**`spring.task.execution.mode=force`** (in `application.properties`): in Boot 4.1, defining
our own `emailExecutor` would make Boot drop its default executor, and then a plain `@Async`
anywhere else would quietly run on the email pool. `force` keeps Boot's default executor, so
only email uses `emailExecutor`. Don't remove it.

## Adding a new template

1. Create `backend/src/main/resources/templates/email/<name>.html`.
2. The name: **lowercase letters, digits and hyphens only, no folders**, e.g.
   `verification-code`, `password-reset`, `rsvp-invitation`. Anything else (`Reset`,
   `auth/reset`, `../x`) is rejected and only logged.
3. Copy `test-email.html` and change the content part:

```html
<!DOCTYPE html>
<!--/* Verification code. Model: name, code */-->
<html xmlns:th="http://www.thymeleaf.org"
      th:replace="~{email/layout :: layout(~{::title}, ~{::content})}">
<head>
  <title>Your verification code</title>
</head>
<body>
  <div th:fragment="content">
    <h1 style="margin:0 0 16px 0;font-family:Arial,Helvetica,sans-serif;font-size:22px;color:#3b174d;"
        th:text="|Hi ${name},|">Hi,</h1>
    <p style="margin:0;font-size:16px;line-height:1.5;color:#000000;">Your code is
      <strong th:text="${code}">123456</strong>.</p>
  </div>
</body>
</html>
```

- `layout.html` gives you the purple header with the "Start My Wedding" wordmark, the
  white card and the footer with the current year. You only write the content.
- **Inline styles only** (`style="..."`), and tables if you need columns. Email clients
  ignore `<style>` blocks and CSS files, and many don't support flexbox or grid.
- Comments: use `<!--/* ... */-->`. A normal `<!-- -->` comment ends up in the sent email.
- Brand colours (from the frontend `index.css`): primary `#3b174d`, secondary `#633a78`,
  accent gold `#b9955b`, background `#f4eaf2`.

## Seeing the emails in dev (Mailpit)

Dev doesn't send real email. Everything goes to **Mailpit**, a fake mail server that
shows the emails in a web inbox.

```bash
docker compose up -d mailpit
```

Then open http://localhost:8025. Every email the app sends shows up there, with an HTML
preview and the raw source. Nothing reaches a real inbox.

If Mailpit isn't running, sending just logs the warning above. The app still starts and
`/actuator/health` stays UP (`management.health.mail.enabled=false`).

Inside Docker Compose the backend reaches Mailpit as `mailpit:1025` (set in
`docker-compose.yml`). From your PC it's `localhost:1025`.

## Configuration (.env)

| Variable | Dev default | Prod |
|---|---|---|
| `MAIL_HOST` | `localhost` | required |
| `MAIL_PORT` | `1025` | required, usually `587` |
| `MAIL_USERNAME` | empty | required |
| `MAIL_PASSWORD` | empty | required |
| `MAIL_FROM` | `no-reply@startmywedding.local` | required |
| `MAIL_SMTP_AUTH` | `false` | required, usually `true` |
| `MAIL_SMTP_STARTTLS` | `false` | required, usually `true` |
| `CONTACT_INBOX` | `contact@startmywedding.local` | required, the team inbox for contact form messages (SMW-74) |

Dev needs none of them. Prod has no defaults, so the app won't start if one is missing.
SMTP connect/read/write timeouts are 5 seconds. Never commit real SMTP credentials.

## Testing your module

- Unit tests: mock `EmailService` (`mock(EmailService.class)`) and `verify` that `send` was
  called with the right template name and model. No SMTP needed.
- Testing a template: see
  `backend/src/test/java/com/startmywedding/common/email/SmtpEmailServiceTest.java`. It
  builds Thymeleaf like Spring Boot does and mocks `JavaMailSender`, so no Spring context
  and no mail server.
