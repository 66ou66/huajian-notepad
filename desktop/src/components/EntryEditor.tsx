import { forwardRef, useCallback, useEffect, useImperativeHandle, useLayoutEffect, useRef } from "react";
import type { KeyboardEvent } from "react";
import { finishEntryAt, type EditorEntry } from "../features/notes/entries";

type CaretPosition = "start" | "end" | number;

export interface EntryEditorHandle {
  /** 聚焦到最后一条（通常在打开笔记、新建笔记后调用）。 */
  focus: () => void;
  /** 当前拥有焦点的条目输入框（用于图片粘贴等需要插入文本的场景）。 */
  getActiveTextarea: () => HTMLTextAreaElement | null;
}

interface EntryEditorProps {
  entries: EditorEntry[];
  onChange: (entries: EditorEntry[]) => void;
  /** 在条目内按 Enter（不带 Shift）时触发，用于小窗里直接保存。不传则保持默认换行行为。 */
  onSave?: () => void;
  fontSize?: number;
  placeholder?: string;
  disabled?: boolean;
  className?: string;
}

function resizeTextarea(textarea: HTMLTextAreaElement | null) {
  if (!textarea) return;
  textarea.style.height = "auto";
  textarea.style.height = `${textarea.scrollHeight}px`;
}

/**
 * 条目化编辑器：
 * - 回车只在本条内换行；
 * - Shift+Enter 结束当前条：给这一条盖上 `YYYY-MM-DD HH:mm` 时间戳（已盖过的不变），
 *   并在下面新起一条空条目；空条目不盖时间；
 * - 时间戳显示在条目右侧，灰色右对齐。
 */
export const EntryEditor = forwardRef<EntryEditorHandle, EntryEditorProps>(function EntryEditor(
  { entries, onChange, onSave, fontSize, placeholder, disabled = false, className = "" },
  ref,
) {
  const textareasRef = useRef<Array<HTMLTextAreaElement | null>>([]);
  const entriesRef = useRef(entries);
  entriesRef.current = entries;
  const activeIndexRef = useRef<number | null>(null);
  const pendingFocusRef = useRef<{ index: number; caret: CaretPosition } | null>(null);
  const saveAfterInputRef = useRef(false);
  const rootRef = useRef<HTMLDivElement>(null);

  // Enter 换行后需要等新内容进入 state 再保存，否则保存的是换行前的旧内容
  useEffect(() => {
    if (!saveAfterInputRef.current) return;
    saveAfterInputRef.current = false;
    onSave?.();
  }, [entries, onSave]);

  const resizeAll = useCallback(() => {
    for (const textarea of textareasRef.current) {
      resizeTextarea(textarea);
    }
  }, []);

  useLayoutEffect(() => {
    resizeAll();
  }, [entries, fontSize, resizeAll]);

  useEffect(() => {
    const root = rootRef.current;
    if (!root || typeof ResizeObserver === "undefined") return undefined;
    const observer = new ResizeObserver(() => resizeAll());
    observer.observe(root);
    return () => observer.disconnect();
  }, [resizeAll]);

  const placeCaret = useCallback((textarea: HTMLTextAreaElement, caret: CaretPosition) => {
    textarea.focus();
    const position =
      caret === "end" ? textarea.value.length : caret === "start" ? 0 : Math.min(caret, textarea.value.length);
    textarea.setSelectionRange(position, position);
  }, []);

  const focusEntry = useCallback(
    (index: number, caret: CaretPosition = "end") => {
      const textarea = textareasRef.current[index];
      if (textarea) {
        placeCaret(textarea, caret);
      } else {
        pendingFocusRef.current = { index, caret };
      }
    },
    [placeCaret],
  );

  // 新条目渲染完成后才存在 DOM 节点，这里补上延迟的聚焦
  useLayoutEffect(() => {
    const pending = pendingFocusRef.current;
    if (!pending) return;
    const textarea = textareasRef.current[pending.index];
    if (!textarea) return;
    pendingFocusRef.current = null;
    placeCaret(textarea, pending.caret);
  }, [entries, placeCaret]);

  useImperativeHandle(
    ref,
    () => ({
      focus: () => {
        const lastIndex = Math.max(0, entriesRef.current.length - 1);
        focusEntry(lastIndex, "end");
      },
      getActiveTextarea: () => {
        const active = document.activeElement;
        if (active instanceof HTMLTextAreaElement && textareasRef.current.includes(active)) {
          return active;
        }
        return null;
      },
    }),
    [focusEntry],
  );

  const finishEntry = useCallback(
    (index: number) => {
      if (disabled) return;
      const result = finishEntryAt(entriesRef.current, index);
      if (result.focusIndex != null) {
        if (result.changed) {
          pendingFocusRef.current = { index: result.focusIndex, caret: "start" };
        } else {
          // 条目结构没变（如对已盖时间的条目再按 Shift+Enter），直接移动焦点
          focusEntry(result.focusIndex, "start");
        }
      }
      if (result.changed) {
        onChange(result.entries);
      }
    },
    [disabled, focusEntry, onChange],
  );

  const handleInput = useCallback(
    (index: number, value: string) => {
      const next = entriesRef.current.map((entry, itemIndex) =>
        itemIndex === index ? { ...entry, text: value } : entry,
      );
      onChange(next);
    },
    [onChange],
  );

  const handleKeyDown = useCallback(
    (index: number, event: KeyboardEvent<HTMLTextAreaElement>) => {
      // 中文输入法选词/组合期间的按键交给输入法处理，不能被我们拦截
      if (event.nativeEvent.isComposing || event.keyCode === 229) return;

      if (event.key === "Enter" && !event.shiftKey && onSave) {
        event.preventDefault();
        const textarea = event.currentTarget;
        const start = textarea.selectionStart;
        const end = textarea.selectionEnd;
        const current = entriesRef.current[index];
        if (current) {
          const nextValue = `${current.text.slice(0, start)}\n${current.text.slice(end)}`;
          const next = entriesRef.current.map((entry, itemIndex) =>
            itemIndex === index ? { ...entry, text: nextValue } : entry,
          );
          entriesRef.current = next;
          pendingFocusRef.current = { index, caret: start + 1 };
          saveAfterInputRef.current = true;
          onChange(next);
        }
        return;
      }

      if (event.key === "Enter" && event.shiftKey) {
        event.preventDefault();
        finishEntry(index);
        return;
      }

      const textarea = event.currentTarget;
      const caretCollapsed = textarea.selectionStart === textarea.selectionEnd;

      if (
        event.key === "ArrowUp" &&
        !event.shiftKey &&
        !event.altKey &&
        !event.ctrlKey &&
        !event.metaKey
      ) {
        if (caretCollapsed && textarea.selectionStart === 0 && index > 0) {
          event.preventDefault();
          focusEntry(index - 1, "end");
        }
        return;
      }

      if (
        event.key === "ArrowDown" &&
        !event.shiftKey &&
        !event.altKey &&
        !event.ctrlKey &&
        !event.metaKey
      ) {
        const end = textarea.value.length;
        if (
          caretCollapsed &&
          textarea.selectionStart === end &&
          index < entriesRef.current.length - 1
        ) {
          event.preventDefault();
          focusEntry(index + 1, "start");
        }
        return;
      }

      // 空的草稿条目上按退格：删掉这条并回到上一条末尾
      if (
        event.key === "Backspace" &&
        !event.altKey &&
        !event.ctrlKey &&
        !event.metaKey &&
        caretCollapsed &&
        textarea.selectionStart === 0 &&
        index > 0
      ) {
        const entry = entriesRef.current[index];
        if (entry && entry.text === "" && entry.time == null) {
          event.preventDefault();
          const next = entriesRef.current.filter((_, itemIndex) => itemIndex !== index);
          pendingFocusRef.current = { index: index - 1, caret: "end" };
          onChange(next);
        }
      }
    },
    [finishEntry, focusEntry, onChange, onSave],
  );

  return (
    <div ref={rootRef} className={`entry-editor ${className}`} data-entry-editor="true">
      {entries.map((entry, index) => (
        <div key={entry.id} className="entry-row" data-entry-row="true">
          <textarea
            ref={(element) => {
              textareasRef.current[index] = element;
            }}
            rows={1}
            value={entry.text}
            onChange={(event) => handleInput(index, event.target.value)}
            onKeyDown={(event) => handleKeyDown(index, event)}
            onFocus={() => {
              activeIndexRef.current = index;
            }}
            placeholder={placeholder}
            disabled={disabled}
            spellCheck={false}
            className="entry-input"
            style={fontSize ? { fontSize: `${fontSize}px` } : undefined}
          />
          <span className="entry-time" data-entry-time="true">
            {entry.time ?? ""}
          </span>
        </div>
      ))}
    </div>
  );
});