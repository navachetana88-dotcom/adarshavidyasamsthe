# Adarsha Vidya Samste — institutional website

A responsive multi-page website for Sri Mallikarjuna Educational Trust (R.), Navachethana Convent and SLG PU College. Frontend uses HTML5, CSS3 and vanilla JavaScript; backend uses Java Servlets, JDBC and MySQL.

## Important before production
This package is a complete starter project, but **must be configured and tested in your environment before it is considered production-ready**. Update the two placeholder emails, confirm course offerings, school policies and concession rules, and review privacy/security requirements. No real admin account or database password is included.

## Project structure
- `index.html`, `about.html`, `admissions.html`: trust website
- `navachethana/`: school sub-site
- `slg-pu-college/`: PU college sub-site
- `assets/`: shared branding, styles, JavaScript and uploaded supplied logo
- `admin/`: login and dashboard interface
- `src/main/java/org/adarsha/`: Servlets, filter and database helper
- `src/main/webapp/WEB-INF/web.xml`: web application configuration
- `database/schema.sql`, `database/data.sql`: schema and seed data
- `pom.xml`: Maven WAR build

## Requirements
- JDK 17 or later
- Apache Maven 3.9+
- MySQL 8.0+
- Apache Tomcat 10.0+ (Jakarta Servlet 5 compatible; Tomcat 10.1 is recommended)

## 1. Create the database
Run in MySQL:
```sql
SOURCE /absolute/path/to/adarsha-vidya-samste/database/schema.sql;
SOURCE /absolute/path/to/adarsha-vidya-samste/database/data.sql;
```

To restore application tables and records from a private SQL backup instead, first keep the backup outside this repository and create a **new, empty** database with your database provider. Set these local environment variables and run the importer:
```bash
export ADARSHA_IMPORT_DUMP_DIR=/absolute/path/to/private/sql-backup
export ADARSHA_IMPORT_DB_HOST=your-mysql-host
export ADARSHA_IMPORT_DB_PORT=3306
export ADARSHA_IMPORT_DB_NAME=adarsha_vidya
export ADARSHA_IMPORT_DB_USER=your-import-user
./database/import_dump.sh
```
The MySQL client prompts for the import user's password. The importer refuses a database that already contains tables and restores only the `adarsha_vidya` application tables; it does not load unrelated database dumps. The SQL files drop and recreate their corresponding tables, so do not point this importer at a database containing data you need to keep. Do not run `schema.sql` or `data.sql` after restoring the snapshot.

The SQL dump was committed to this public repository and included administrator password hashes and admission enquiry records. Removing the files from the current version does not erase prior commits; purge them from Git history and rotate any credentials that may have been exposed. After restoring a private backup, replace all imported admin accounts with an account you control before enabling the live login. Use the secure password procedure below; do not rely on any imported password.

For an existing installation, run `database/migrations/20261126_add_management_profiles.sql` as a database administrator before deploying the management profile upload feature. It creates the table used to save profile names, designations and portrait paths. The admin dashboard's Management profiles section accepts JPG/PNG portraits up to 5 MB.
For existing databases, run `database/migrations/20261125_add_admission_details.sql` as a database administrator before deploying the updated admission form. Existing enquiry rows are preserved and keep `NULL` for the newly added fields; new submissions require gender, date of birth, and 10th percentage.
For existing databases, run `database/migrations/20261126_add_puc_course_details.sql` as a database administrator before deploying the updated admissions forms. SLG PU College enquiries require a subject combination (PCMB/PCMC for Science, EBAS/EBAC for Commerce) and a medium of instruction (Kannada, English, or Hindi); the selections are saved with the enquiry.
For existing databases, run `database/migrations/20261125_add_gallery_category.sql` if it has not already been applied, then run `database/migrations/20261126_split_gallery_tables.sql` as a database administrator. The split migration copies existing records into separate `campus_gallery` and `activities_gallery` tables before the application uses them. The old `gallery` table remains as a backup and is no longer read or written by the application. New installations create both separate tables through `database/schema.sql`.
Create a dedicated MySQL application account (do not use root):
```sql
CREATE USER 'adarsha_app'@'localhost' IDENTIFIED BY 'REPLACE_WITH_A_LONG_RANDOM_PASSWORD';
GRANT SELECT, INSERT, UPDATE, DELETE ON adarsha_vidya.* TO 'adarsha_app'@'localhost';
FLUSH PRIVILEGES;
```
Set server-side environment variables before starting Tomcat:
- `ADARSHA_DB_URL=jdbc:mysql://localhost:3306/adarsha_vidya?useUnicode=true&characterEncoding=UTF-8&serverTimezone=Asia/Kolkata`
- `ADARSHA_DB_USER=adarsha_app`
- `ADARSHA_DB_PASSWORD=...`
- Optional `ADARSHA_UPLOAD_DIR` — writable storage root for gallery photos. If omitted, photos go under `${user.home}/adarsha-uploads/gallery`.

Keep database variables outside the public web root and never commit secrets to source control. The upload directory must be writable by Tomcat and outside the deployed web root.

## 2. Create the first administrator
The login expects a PBKDF2-HMAC-SHA256 hash formatted as `PBKDF2$BASE64_SALT$BASE64_HASH`, with 210,000 iterations. From Command Prompt, open the `database` folder and run:
```bat
javac HashPassword.java
java HashPassword
```
The utility asks for the password twice without displaying it, then prints the hash. Use a unique password with at least 12 characters. If restoring the dump, first remove existing administrator accounts, then insert your account with the printed hash:
```sql
DELETE FROM admin_users;
INSERT INTO admin_users(username,password_hash,active)
VALUES ('choose-a-username','PASTE_GENERATED_HASH_HERE',TRUE);
```
Never store a plaintext password or share the generated hash. Restrict database access.

## 3. Build and deploy
From this directory:
```bash
mvn clean package
```
Copy `target/adarsha.war` to Tomcat's `webapps/` directory. For local HTTP testing, change `<secure>true</secure>` to `<secure>false</secure>` in `src/main/webapp/WEB-INF/web.xml` before building. Start Tomcat and open `http://localhost:8080/adarsha/`. Depending on deployment context, use `/adarsha/` as the base path. Static pages work without the database; admission submissions and admin functions require database configuration.
The WAR includes the root HTML pages and the `assets/`, `admin/`, `navachethana/` and `slg-pu-college/` site resources.

## 4. Deploy the combined site and backend to Render
The repository includes `render.yaml` and a multi-stage `Dockerfile`. The Docker image builds the WAR from source and serves both the website and Java API from the same Render web service and origin. This avoids cross-origin API and admin-session-cookie configuration.

1. Create a MySQL 8 database with a provider that allows connections from Render. Render does not provide a managed MySQL database. Run `database/schema.sql` and `database/data.sql` against a new database; for an existing database, apply the migrations listed above instead of re-running the seed script.
2. In Render, create a Blueprint from this repository and deploy the `adarsha-vidya-fullstack` web service. The included `render.yaml` prompts for `ADARSHA_DB_URL`, `ADARSHA_DB_USER`, and `ADARSHA_DB_PASSWORD`; set these to the database's connection details in Render, not in source files. Use the provider's SSL connection settings in the JDBC URL when required.
3. After the deployment is healthy, test the site and `/api/announcements`. Point your custom domain to this combined web service only after verifying it; the existing static-site service can remain available until then.

The application stores uploaded gallery and management images on local disk. Render's default filesystem is ephemeral, so uploads will be lost on redeploy/restart unless you attach a persistent disk and set `ADARSHA_UPLOAD_DIR` to its mount path (for example `/var/data/adarsha-uploads`). Keep the disk outside the deployed web root. Free web services may sleep when idle.

For the Render deployment, which installs the WAR as `ROOT.war`, these endpoints start at `/api`. When deploying locally as `/adarsha.war`, prefix them with `/adarsha`.

## 5. Endpoint summary
- `POST /adarsha/api/admissions` — accepts a JSON admission enquiry, validates required fields, saves using JDBC prepared statements and returns a unique reference.
- `POST /adarsha/api/login` — admin authentication.
- `POST /adarsha/api/logout` — invalidate admin session.
- `GET /adarsha/api/admin/enquiries` — authenticated enquiry list (up to 1,000).
- `PATCH /adarsha/api/admin/enquiries` — update enquiry status.
- `GET /adarsha/api/admin/enquiries?format=csv` — authenticated CSV export.
- `GET /adarsha/api/announcements` — public active announcements.
- `POST /adarsha/api/announcements` — authenticated create announcement.
- `GET /adarsha/api/gallery?category=campus` — public active Campus Gallery metadata.
- `GET /adarsha/api/gallery?category=activities` — public active Activities and Celebrations metadata (default when category is omitted).
- `GET /adarsha/api/gallery/image/{category}/{id}` — public image for an active item in `campus` or `activities`.
- `POST /adarsha/api/gallery` — authenticated photo upload (JPG/PNG, up to 5 MB and 16 megapixels); multipart field `category` must be `campus` or `activities`. An image already active in the other section cannot be uploaded again there; duplicate cross-section uploads return HTTP 409.
- `DELETE /adarsha/api/gallery/{category}/{id}` — authenticated photo removal from that category's separate table.
- `GET /adarsha/api/management` — public management profiles.
- `GET /adarsha/api/management/image/{id}` — public management portrait.
- `POST /adarsha/api/management` — authenticated management profile and portrait upload.
- `DELETE /adarsha/api/management/{id}` — authenticated management profile removal.
- `GET /adarsha/api/contact` — public contact settings.
- `PUT /adarsha/api/contact` — authenticated contact updates.

The form JavaScript uses relative `api/admissions` URLs. When pages are served under Tomcat's `/adarsha/` context, nested pages' relative URLs need context-aware routing. If deploying with a non-root context, update each form's `data-endpoint` to an absolute context path such as `/adarsha/api/admissions`, or add a base-path configuration to `main.js`.

## 6. Security and production checklist
- Enforce HTTPS in production. Session cookies are marked secure in `web.xml`; turn this off only for local HTTP testing and restore it before deployment.
- Configure CSRF protection for state-changing admin endpoints. SameSite cookies alone are not a complete CSRF defence.
- Add login rate limiting, audit logging, account recovery and administrator password rotation.
- Consider a maintained JSON library instead of the small constrained JSON reader included here; test all input shapes. Add centralized error handling.
- Validate and encode all user-provided data; render admin values with `textContent`, not HTML interpolation.
- Do not publish student details, enquiry data or images without authorization/consent.
- Gallery and management photo uploads are available to authenticated administrators. The server verifies and re-encodes JPG/PNG image content, enforces file and pixel limits, and stores randomized filenames under `ADARSHA_UPLOAD_DIR/gallery` or `ADARSHA_UPLOAD_DIR/management` (or `${user.home}/adarsha-uploads/`) outside the executable web root. Ensure the Tomcat service account can write to these directories and retain appropriate backups.
- Configure CSP, HSTS, X-Content-Type-Options, Referrer-Policy, frame protections, secure headers, backups and database least privilege.
- Confirm admission-concession rules with the trust; banner content is an announcement and not a legally complete policy.

## 7. Responsive and functional testing
Manually test browser widths: 360, 390, 768, 1024 and 1440 px. Check mobile menu, keyboard focus, reduced-motion preference, continuous announcement ticker, validation, failed API response, successful submission, duplicate enquiries, login failure, session expiry, gallery uploads (including invalid, oversized and cross-section duplicate images), status updates and CSV export. Run accessibility checks and test with keyboard-only navigation.

## 8. Notes
- Public school contact: `navachetana88@gmail.com`; PU college contact: `slgpucollege2023@gmail.com`.
- The supplied logo is included at `assets/images/institution-logo.jpeg`.
- Campus Moments on the main home page displays approved photos added by an administrator.
- Result and fee-concession statements reflect the information supplied in the brief; confirm the relevant academic year and precise eligibility/allocation terms before public use.
