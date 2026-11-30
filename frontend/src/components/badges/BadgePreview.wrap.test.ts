import { describe, expect, it } from "vitest";
import { wrapHtmlPreviewDocument } from "./BadgePreview";

describe("wrapHtmlPreviewDocument", () => {
  it("wraps fragments with about:blank base so preview does not inherit /admin URLs", () => {
    const doc = wrapHtmlPreviewDocument(
      '<style>.rgm-top{}</style><div data-rgm-top-repos="1">top</div>',
    );
    expect(doc).toContain("<!DOCTYPE html>");
    expect(doc).toContain('<base href="about:blank">');
    expect(doc).toContain('data-rgm-top-repos="1"');
  });

  it("injects base into existing full documents without a base tag", () => {
    const doc = wrapHtmlPreviewDocument(
      '<!DOCTYPE html><html><head><meta charset="utf-8"></head><body>x</body></html>',
    );
    expect(doc).toContain('<head><base href="about:blank"><meta charset="utf-8">');
  });

  it("leaves documents that already declare a base tag unchanged", () => {
    const raw =
      '<!DOCTYPE html><html><head><base href="https://example.test/"></head><body>x</body></html>';
    expect(wrapHtmlPreviewDocument(raw)).toBe(raw);
  });
});
