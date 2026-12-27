# Sesle content reports

The Android client opens a separate, in-app form from the History or generated draft menu. It sends a report only after the user confirms. The displayed excerpt is optional and excluded by default. The feature is enabled when a controlled HTTPS `/reports` URL is set as the `sesleContentReportUrl` Gradle property.

Deploy this Worker separately from personal speech or AI Workers. Bind `REPORTS` to a private KV namespace and `REPORT_LIMIT` to a rate limiter. Incoming IP addresses are used only by the rate limiter and are not added to the reports. The Worker stores the reason, source, app version, build and optional selected excerpt for 30 days. There is no public endpoint to read the reports.

Before production, assign access to the people handling reports, record who will check the queue, and publish a privacy policy that describes optional reports and their retention. Configure the app to link to that policy and test a report from an Android device using the final endpoint. Run `node --test content-reports/test.mjs` from `worker/` for the API checks.
