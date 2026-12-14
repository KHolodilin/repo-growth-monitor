import { describe, expect, it } from "vitest";
import { samePublicationPolicy, type PublicationPolicy } from "./publicationApi";

const policy: PublicationPolicy = {
  dashboard: true,
  traffic: true,
  stats: true,
  search: true,
  topics: true,
  growthEvents: true,
};

describe("samePublicationPolicy", () => {
  it("compares every saved publication preference", () => {
    expect(samePublicationPolicy(policy, policy)).toBe(true);
    expect(samePublicationPolicy(null, policy)).toBe(false);
    expect(samePublicationPolicy(policy, undefined)).toBe(false);
    for (const key of Object.keys(policy) as (keyof PublicationPolicy)[]) {
      expect(samePublicationPolicy(policy, { ...policy, [key]: false })).toBe(false);
    }
  });
});
