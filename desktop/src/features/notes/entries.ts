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

/** 第 index 条在整篇正文里的起始偏移（每条之间用空行 "\n\n" 分隔）。 */
export function entryStartOffset(entries: Pick<NoteEntry, "text">[], index: number): number {
  let offset = 0;
  for (let i = 0; i < index && i < entries.length; i += 1) {
    offset += entries[i].text.length + 2;
  }
  return offset;
}

/**
 * 根据整篇正文里的光标偏移找到所属条目：
 * - 落在某条范围内（含末尾）就属于这一条；
 * - 落在两条之间的空行上时归到下面那一条；
 * - 超出末尾时归到最后一条。
 */
export function entryIndexAtOffset(entries: Pick<NoteEntry, "text">[], offset: number): number {
  if (entries.length === 0) return 0;
  let start = 0;
  for (let i = 0; i < entries.length; i += 1) {
    const end = start + entries[i].text.length;
    if (offset <= end) return i;
    if (i + 1 < entries.length && offset < end + 2) return i + 1;
    start = end + 2;
  }
  return entries.length - 1;
}

/**
 * 单文本框编辑时把整篇正文的新值映射回条目：
 * - 改动只落在某一条内部（输入、删除、输入法组合、条内换行等）时，只改那一条的文字，
 *   保留条目 id 与已盖的时间戳；
 * - 改动跨过条目分隔（例如删掉空行合并条目、粘贴多段、整篇替换）时，
 *   按空行重新拆分并与旧条目对齐。
 */
export function applyContentEdit(entries: EditorEntry[], nextContent: string): EditorEntry[] {
  const previousContent = entriesToContent(entries);
  if (nextContent === previousContent) return entries;

  const oldLength = previousContent.length;
  const newLength = nextContent.length;
  const minLength = Math.min(oldLength, newLength);

  let prefix = 0;
  while (
    prefix < minLength &&
    previousContent.charCodeAt(prefix) === nextContent.charCodeAt(prefix)
  ) {
    prefix += 1;
  }

  let oldEnd = oldLength;
  let newEnd = newLength;
  while (
    oldEnd > prefix &&
    newEnd > prefix &&
    previousContent.charCodeAt(oldEnd - 1) === nextContent.charCodeAt(newEnd - 1)
  ) {
    oldEnd -= 1;
    newEnd -= 1;
  }

  const replacement = nextContent.slice(prefix, newEnd);
  let start = 0;
  for (let i = 0; i < entries.length; i += 1) {
    const entry = entries[i];
    const end = start + entry.text.length;
    if (prefix >= start && oldEnd <= end) {
      const text =
        entry.text.slice(0, prefix - start) + replacement + entry.text.slice(oldEnd - start);
      const next = entries.slice();
      next[i] = { ...entry, text };
      return next;
    }
    start = end + 2;
  }

  return reconcileEntriesWithContent(entries, nextContent);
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