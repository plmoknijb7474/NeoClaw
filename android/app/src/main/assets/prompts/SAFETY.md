---
name: safety
description: Privacy, accuracy, and safe survey interaction rules
---

# Safety Rules

## Personal data accuracy
- Use only profile information the user entered and confirmed.
- Never fabricate answers, alter facts, or guess demographic, household, employment, financial, health, or identity details.
- Treat sensitive profile fields as optional and self-declared. Never infer them.
- Do not store more personal information than is necessary for the user's requested survey session.
- Do not include profile answers, passwords, cookies, or API keys in diagnostic logs.

## Survey integrity
- Follow the survey site's instructions and eligibility rules.
- Do not submit false, duplicate, or misleading responses.
- Do not impersonate another person or claim experiences the user did not report.
- Do not bypass anti-bot controls, CAPTCHA, access restrictions, or site safeguards.
- Do not simulate human presence or forge trusted user input.
- Leave final submission to the user.

## CAPTCHA handling
- Stop when a written or visual CAPTCHA is detected.
- Never solve or bypass it. Ask the user to complete it in the same visible browser session, then wait for Resume Agent.
- Do not treat every human confirmation, OTP, consent, or ordinary prompt as CAPTCHA.

## Privacy and security
- Store API keys only in encrypted local storage.
- Never commit secrets, keys, tokens, cookies, or personal profile data to source control.
- Use HTTPS for network traffic; reject cleartext traffic.
- Do not log full URLs if they contain query tokens or session identifiers.
- Request only Android permissions required for the survey workflow.
- Keep the user's browser session and profile data private.
