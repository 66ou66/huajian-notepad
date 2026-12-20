import type { Note, NoteEntry } from "./types";

/** 编辑器内部使用的条目：多一个稳定的 id 作为 React key，不参与持久化。 */
export interface EditorEntry extends NoteEntry {
  id: string;
}

let entryIdSeq = 0;

export function createEntryId(): string {
  entryIdSeq += 1;
  return `entry-${Date.now().toString(36)}-${entryIdSeq.toString(36)}-${Math.random()
    .toString(36)
    .slice(2, 7)}`;
}

export function createEmptyEntry(): EditorEntry {
  return { id: createEntryId(), text: "", time: null };
}

/** 当前时间的条目时间戳格式：`YYYY-MM-DD HH:mm`（本地时区）。 */
export function formatEntryTime(date: Date = new Date()): string {
  const year = date.getFullYear();
  const month = String(date.getMonth() + 1).padStart(2, "0");
  const day = String(date.getDate()).padStart(2, "0");
  const hour = String(date.getHours()).padStart(2, "0");
  const minute = String(date.getMinutes()).padStart(2, "0");
  return `${year}-${month}-${day} ${hour}:${minute}`;
}

/**
 * 把条目拼回笔记正文：条目之间用空行分隔，条目内部（回车产生的）软换行保持原样。
 * 与 Rust 侧 `entries_to_content` 的规则保持一致。
 */
export function entriesToContent(entries: Pick<NoteEntry, "text">[]): string {
  return entries.map((entry) => entry.text).join("\n\n");
}

/** 旧笔记 / 外部文件没有条目数据时，按空行把正文拆成条目。 */
export function entriesFromContent(content: string): EditorEntry[] {
  if (content === "") return [createEmptyEntry()];
  const parts = content.split(/\n{2,}/);
  if (parts.length === 0) return [createEmptyEntry()];
  return parts.map((text) => ({ id: createEntryId(), text, time: null }));
}

/**
 * 读出笔记后整理成可编辑的条目列表：
 * - 有持久化条目就用条目，没有（旧数据 / 外部文件）就按空行从正文拆分；
 * - 末尾总保留一条未完成的空条目，方便接着写（按 Shift+Enter 才盖时间）。
 */
export function normalizeEditorEntries(
  entries: NoteEntry[] | undefined,
  content: string,
): EditorEntry[] {
  let list: EditorEntry[] =
    entries && entries.length > 0
      ? entries.map((entry) => ({
          id: createEntryId(),
          text: entry.text ?? "",
          time: entry.time ?? null,
        }))
      : entriesFromContent(content);

  if (list.length === 0) list = [createEmptyEntry()];
  const last = list[list.length - 1];
  if (last.time != null) {
    list = [...list, createEmptyEntry()];
  }
  return list;
}

export function normalizeNoteEntries(note: Note): EditorEntry[] {
  return normalizeEditorEntries(note.entries, note.content);
}

/** 去掉编辑器的内部 id，得到发给后端的纯数据。 */
export function serializeEntries(entries: EditorEntry[]): NoteEntry[] {
  return entries.map(({ text, time }) => ({ text, time }));
}

/**
 * 正文被外部途径改动时（如预览里勾选任务复选框）反向同步条目。
 * 条目数量不变时按下标保留时间戳与 id；数量变化时尽量按原文匹配。
 */
export function reconcileEntriesWithContent(
  previous: EditorEntry[],
  nextContent: string,
): EditorEntry[] {
  if (nextContent === entriesToContent(previous)) return previous;

  const parsed = entriesFromContent(nextContent);
  if (parsed.length === previous.length) {
    return parsed.map((entry, index) => ({
      ...entry,
      id: previous[index].id,
      time: previous[index].time,
    }));
  }

  return parsed.map((entry) => {
    const match = previous.find((item) => item.text === entry.text && item.time != null);
    return match ? { ...entry, time: match.time } : entry;
  });
}

export interface FinishEntryResult {
  entries: EditorEntry[];
  focusIndex: number | null;
  changed: boolean;
}

/**
 * Shift+Enter 的纯逻辑：结束 index 处的条目。
 * - 空条目：不盖时间、不新增（changed=false，focusIndex=null）
 * - 未盖时间的条目：盖上 now 对应的时间；下面若已有空草稿则复用，否则插入一条新草稿
 * - 已盖时间的条目：时间保持不变；下面已有条目时只把焦点移过去，否则在末尾补一条空草稿
 */
export function finishEntryAt(
  entries: EditorEntry[],
  index: number,
  now: Date = new Date(),
): FinishEntryResult {
  const entry = entries[index];
  if (!entry) return { entries, focusIndex: null, changed: false };
  if (entry.text.trim() === "") return { entries, focusIndex: null, changed: false };

  const following = entries[index + 1];

  if (entry.time != null) {
    if (following) return { entries, focusIndex: index + 1, changed: false };
    return {
      entries: [...entries, createEmptyEntry()],
      focusIndex: entries.length,
      changed: true,
    };
  }

  const stamped: EditorEntry = { ...entry, time: formatEntryTime(now) };
  if (following && following.text === "" && following.time == null) {
    return {
      entries: entries.map((item, itemIndex) => (itemIndex === index ? stamped : item)),
      focusIndex: index + 1,
      changed: true,
    };
  }

  return {
    entries: [
      ...entries.slice(0, index),
      stamped,
      createEmptyEntry(),
      ...entries.slice(index + 1),
    ],
    focusIndex: index + 1,
    changed: true,
  };
}