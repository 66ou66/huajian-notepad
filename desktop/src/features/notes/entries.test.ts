import { describe, expect, test } from "vitest";
import {
  entriesFromContent,
  entriesToContent,
  finishEntryAt,
  formatEntryTime,
  normalizeEditorEntries,
  reconcileEntriesWithContent,
  serializeEntries,
  type EditorEntry,
} from "./entries";

const entry = (text: string, time: string | null = null): EditorEntry => ({
  id: `id-${text}-${time ?? "none"}`,
  text,
  time,
});

describe("formatEntryTime", () => {
  test("formats local time as YYYY-MM-DD HH:mm", () => {
    expect(formatEntryTime(new Date(2026, 11, 19, 14, 30))).toBe("2026-12-19 14:30");
    expect(formatEntryTime(new Date(2026, 0, 2, 3, 4))).toBe("2026-01-02 03:04");
  });
});

describe("content <-> entries", () => {
  test("joins entries with blank lines and keeps soft newlines", () => {
    expect(entriesToContent([{ text: "第一行\n第二行" }, { text: "第二条" }])).toBe(
      "第一行\n第二行\n\n第二条",
    );
  });

  test("splits legacy content into paragraphs without times", () => {
    const parsed = entriesFromContent("一\n\n二\n三\n\n四");
    expect(parsed.map((item) => item.text)).toEqual(["一", "二\n三", "四"]);
    expect(parsed.every((item) => item.time === null)).toBe(true);
  });

  test("empty content becomes one empty entry", () => {
    const parsed = entriesFromContent("");
    expect(parsed).toHaveLength(1);
    expect(parsed[0].text).toBe("");
    expect(parsed[0].time).toBeNull();
  });

  test("serializeEntries strips editor ids", () => {
    expect(serializeEntries([entry("a", "2026-12-19 14:30")])).toEqual([
      { text: "a", time: "2026-12-19 14:30" },
    ]);
  });
});

describe("normalizeEditorEntries", () => {
  test("appends a draft entry after a finished last entry", () => {
    const list = normalizeEditorEntries([{ text: "完成了", time: "2026-12-19 14:30" }], "完成了");
    expect(list.map((item) => [item.text, item.time])).toEqual([
      ["完成了", "2026-12-19 14:30"],
      ["", null],
    ]);
  });

  test("keeps an unfinished last entry as the draft", () => {
    const list = normalizeEditorEntries([{ text: "写了一半", time: null }], "写了一半");
    expect(list).toHaveLength(1);
    expect(list[0].text).toBe("写了一半");
    expect(list[0].time).toBeNull();
  });

  test("falls back to content when entries are missing", () => {
    const list = normalizeEditorEntries(undefined, "旧笔记一\n\n旧笔记二");
    expect(list.map((item) => item.text)).toEqual(["旧笔记一", "旧笔记二"]);
  });

  test("empty note becomes a single empty draft", () => {
    const list = normalizeEditorEntries([], "");
    expect(list).toHaveLength(1);
    expect(list[0].text).toBe("");
  });
});

describe("finishEntryAt (Shift+Enter)", () => {
  const now = new Date(2026, 11, 19, 14, 30);

  test("stamps the finished entry and starts a new draft", () => {
    const entries = [entry("第一条")];
    const result = finishEntryAt(entries, 0, now);
    expect(result.changed).toBe(true);
    expect(result.focusIndex).toBe(1);
    expect(result.entries.map((item) => [item.text, item.time])).toEqual([
      ["第一条", "2026-12-19 14:30"],
      ["", null],
    ]);
    expect(result.entries[0].id).toBe(entries[0].id);
  });

  test("keeps soft newlines from Enter inside the same entry", () => {
    const entries = [entry("第一行\n第二行")];
    const result = finishEntryAt(entries, 0, now);
    expect(result.entries[0].text).toBe("第一行\n第二行");
    expect(result.entries[0].time).toBe("2026-12-19 14:30");
  });

  test("does not stamp empty entries and does nothing", () => {
    const entries = [entry("   ")];
    const result = finishEntryAt(entries, 0, now);
    expect(result.changed).toBe(false);
    expect(result.focusIndex).toBeNull();
    expect(result.entries).toBe(entries);
    expect(result.entries[0].time).toBeNull();
  });

  test("reuses an existing empty draft below instead of adding another", () => {
    const entries = [entry("第一条"), entry("")];
    const result = finishEntryAt(entries, 0, now);
    expect(result.changed).toBe(true);
    expect(result.focusIndex).toBe(1);
    expect(result.entries).toHaveLength(2);
    expect(result.entries[0].time).toBe("2026-12-19 14:30");
    expect(result.entries[1].text).toBe("");
  });

  test("never overwrites an existing timestamp on edit", () => {
    const entries = [entry("改过的文字", "2026-12-18 09:00")];
    const result = finishEntryAt(entries, 0, now);
    expect(result.entries[0].time).toBe("2026-12-18 09:00");
    expect(result.entries[1]).toMatchObject({ text: "", time: null });
  });

  test("moves focus to the next entry when pressing Shift+Enter on a stamped entry", () => {
    const entries = [
      entry("第一条", "2026-12-18 09:00"),
      entry("第二条", "2026-12-18 09:05"),
    ];
    const result = finishEntryAt(entries, 0, now);
    expect(result.changed).toBe(false);
    expect(result.focusIndex).toBe(1);
    expect(result.entries).toBe(entries);
  });

  test("ignores out of range index", () => {
    const entries = [entry("x")];
    expect(finishEntryAt(entries, 3, now).changed).toBe(false);
  });
});

describe("reconcileEntriesWithContent", () => {
  test("returns same reference when content unchanged", () => {
    const entries = [entry("a", "2026-12-19 14:30"), entry("")];
    expect(reconcileEntriesWithContent(entries, entriesToContent(entries))).toBe(entries);
  });

  test("keeps timestamps and ids by index when content is edited externally", () => {
    const entries = [entry("- [ ] 任务", "2026-12-19 14:30"), entry("")];
    const next = reconcileEntriesWithContent(entries, "- [x] 任务\n\n");
    expect(next.map((item) => [item.text, item.time])).toEqual([
      ["- [x] 任务", "2026-12-19 14:30"],
      ["", null],
    ]);
    expect(next[0].id).toBe(entries[0].id);
  });
});