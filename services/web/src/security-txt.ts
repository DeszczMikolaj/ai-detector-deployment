// /.well-known/security.txt (RFC 9116): where to report a vulnerability.
// Expires must stay within a year; test/security-txt.test.ts fails after that date, so the
// contact is checked at least once a year.
export const SECURITY_TXT = `Contact: mailto:273169@student.pwr.edu.pl
Expires: 2027-12-01T00:00:00.000Z
Preferred-Languages: pl, en
Policy: https://github.com/DeszczMikolaj/ai-detector-deployment/blob/main/SECURITY.md
`;
