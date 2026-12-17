---
name: ecommerce-ui-audit
description: Run a multi-page responsive layout audit for this ecommerce project, checking overflow, overlapping controls, table wrapping and runtime errors. Use when asked to check or verify page layouts across screen widths. Do not use for other projects or non-UI tests.
---

# Ecommerce UI Audit

Inspect every 青屿商城 page at mobile and desktop widths with headless Chrome. The script logs in anonymous/user/admin roles, prepares a normal user with cart and order data, then reports layout defects with a non-zero exit code when any page fails.

## Prerequisites

- Run the app against the **test database** (`DB_NAME=ecommerce_test`) so audit data does not pollute development data.
- Start the app with a demo admin and mock payment gateway:

```powershell
$env:DB_PASSWORD = "<local ecommerce password>"
$env:DB_PORT = "5433"
$env:DB_NAME = "ecommerce_test"
$env:SERVER_PORT = "18091"
$env:APP_PAYMENT_PROVIDER = "mock"
$env:APP_DEMO_ADMIN_ENABLED = "true"
$env:APP_DEMO_ADMIN_PASSWORD = "LayoutCheck123"
mvn.cmd spring-boot:run
```

Wait until the login page responds before auditing. If the port is occupied, choose another free port and update `--base-url`.

## Run

```powershell
$env:AUDIT_ADMIN_PASSWORD = "LayoutCheck123"
node ".trae\skills\ecommerce-ui-audit\scripts\audit-layout.js" `
  --base-url "http://localhost:18091/ecommerce" `
  --json "target\ui-audit\report.json"
```

Defaults: widths `320,375,768,1280,1400`, height `900`, admin username `admin`, and an auto-registered normal user named `audit_<timestamp>`. The auto user adds cart items, creates one pending order and one mock payment so cart, checkout, order and payment pages render real content.

Common options:

| Option | Purpose |
|---|---|
| `--admin-password` | Admin password; defaults to `AUDIT_ADMIN_PASSWORD` env var |
| `--user-username` / `--user-password` | Reuse an existing normal user instead of registering one |
| `--widths 375,1400` | Override tested widths |
| `--only anon,user,admin` | Limit role groups (anonymous pages need no login) |
| `--pages cart,checkout` | Limit page keys from the table below |
| `--screenshots` | Save screenshots for every check; failing checks are always saved |
| `--out-dir target/ui-audit` | Screenshot directory |
| `--json path` | Write the full JSON report |
| `--headed` | Show the Chrome window for manual inspection |

## Pages

| Key | Role | Path |
|---|---|---|
| `index` | anon | `index.html` |
| `login` | anon | `login.html` |
| `register` | anon | `register.html` |
| `product-detail` | anon | `product-detail.html?id=<seed product>` |
| `cart` | user | `cart.html` |
| `checkout` | user | `checkout.html?cartIds=<prepared cart>` |
| `order` | user | `order.html` |
| `coupon-center` | user | `coupon-center.html` |
| `favorites` | user | `favorites.html` |
| `address` | user | `address.html` |
| `profile` | user | `profile.html` |
| `payment` | user | `payment.html?paymentNo=<prepared payment>` |
| `admin-dashboard` | admin | `admin-dashboard.html` |
| `admin-product` | admin | `admin-product.html` |
| `admin-category` | admin | `admin-category.html` |
| `admin-review` | admin | `admin-review.html` |
| `admin-coupon` | admin | `admin-coupon.html` |
| `admin-payment` | admin | `admin-payment.html` |
| `admin-refund` | admin | `admin-refund.html` |
| `admin-after-sale` | admin | `admin-after-sale.html` |
| `admin-order` | admin | `order.html` |

When adding a page, add its entry to `PAGES` at the top of `scripts/audit-layout.js`.

## What Is Checked

- Horizontal page overflow (`scrollWidth > clientWidth`) with offending elements that are not inside a scroll container.
- Overlapping clickable controls (`a[href]`, `button`, `input`, `select`, `textarea`, `.btn`, `[role=button]`), ignoring containment.
- Visible tables that are not wrapped by a scroll container and overflow the viewport (card-mode `.responsive-cards` tables are skipped).
- Console errors, uncaught page errors, HTTP 4xx/5xx responses except the expected anonymous `/api/user/info` 401, and unexpected redirects such as an admin page bouncing to `login.html`.

## Rules

- Never commit passwords or reports. Screenshots, JSON reports and other audit artifacts go under `target/` and must be deleted after the audit when they were created only for verification.
- Read `target/ui-audit/report.json` or the console output for exact selectors; fix the page or `common.css` instead of weakening the audit checks.
- Re-run the script after fixes and before committing. For a quick targeted check use `--pages` or `--only`.
- Do not run this against production or the real payment gateway.
- The repository root is the directory containing `pom.xml`; do not assume the stale `f:\Program Files (x86)\trae_projects\e_business` path exists.
- Browser defaults: `PUPPETEER_CORE_PATH` (`E:/dev-data/npm-global/node_modules/puppeteer-core`) and `CHROME_PATH` (`C:/Program Files/Google/Chrome/Application/chrome.exe`); override both env vars when the machine layout differs.
