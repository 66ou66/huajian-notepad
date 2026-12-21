import {
  forwardRef,
  useCallback,
  useEffect,
  useImperativeHandle,
  useLayoutEffect,
  useMemo,
  useRef,
} from "react";
import type { ChangeEvent, KeyboardEvent } from "react";
import {
  applyContentEdit,
  entriesToContent,
  entryIndexAtOffset,
  entryStartOffset,
  finishEntryAt,
  type EditorEntry,
} from "../features/notes/entries";

type CaretTarget = { start: number; end?: number };

export interface EntryEditorHandle {
  /** 聚焦到正文末尾（通常在打开笔记、新建笔记后调用）。 */
  focus: () => void;
  /** 当前拥有焦点的输入框（用于图片粘贴等需要插入文本的场景）。 */
  getActiveTextarea: () => HTMLTextAreaElement | null;
}

interface EntryEditorProps {
  entries: EditorEntry[];
  onChange: (entries: EditorEntry[]) => void;
  /** 按 Enter 或 Shift+Enter 后触发，用于立即保存。 */
  onSave?: () => void;
  /** 是否在右侧显示条目时间戳列，默认显示。 */
  showTimes?: boolean;
  fontSize?: number;
  placeholder?: string;
  disabled?: boolean;
  className?: string;
}

/** 时间戳列宽度占位样例：所有时间戳都是同样长度的 `YYYY-MM-DD HH:mm`。 */
const TIME_SAMPLE = "2026-12-21 21:44";
const TIME_FONT_SIZE = 12;
const TIME_BOTTOM_GAP = 4;

const MIRROR_STYLE_PROPERTIES = [
  "fontFamily",
  "fontSize",
  "fontWeight",
  "fontStyle",
  "letterSpacing",
  "lineHeight",
  "wordBreak",
  "overflowWrap",
  "tabSize",
  "textTransform",
  "fontVariantNumeric",
] as const;

function resizeTextarea(textarea: HTMLTextAreaElement | null) {
  if (!textarea) return;
  textarea.style.height = "auto";
  textarea.style.height = `${textarea.scrollHeight}px`;
}

/**
 * 单文本框 + 时间戳浮层编辑器：
 * - 全部条目拼成一个多行文本框（条目之间用空行分隔），Ctrl+A、鼠标跨条目拖选、
 *   复制粘贴和撤销都由浏览器原生完成；
 * - 回车只在本条内换行；Shift+Enter 结束当前条：给这一条盖上 `YYYY-MM-DD HH:mm`
 *   时间戳（已盖过的不变），并在下面新起一条空条目；空条目不盖时间；
 * - 时间戳用隐藏镜像测量出每条最后一行的位置，显示在右侧灰色右对齐。
 */
export const EntryEditor = forwardRef<EntryEditorHandle, EntryEditorProps>(function EntryEditor(
  {
    entries,
    onChange,
    onSave,
    showTimes = true,
    fontSize,
    placeholder,
    disabled = false,
    className = "",
  },
  ref,
) {
  const rootRef = useRef<HTMLDivElement>(null);
  const textareaRef = useRef<HTMLTextAreaElement>(null);
  const mirrorRef = useRef<HTMLDivElement>(null);
  const timeRefs = useRef<Array<HTMLSpanElement | null>>([]);
  const entriesRef = useRef(entries);
  entriesRef.current = entries;
  const onSaveRef = useRef(onSave);
  onSaveRef.current = onSave;
  const pendingCaretRef = useRef<CaretTarget | null>(null);
  const saveAfterChangeRef = useRef(false);

  const content = useMemo(() => entriesToContent(entries), [entries]);

  const applyCaret = useCallback((target: CaretTarget) => {
    const textarea = textareaRef.current;
    if (!textarea) return;
    const length = textarea.value.length;
    const start = Math.min(Math.max(target.start, 0), length);
    const end = Math.min(Math.max(target.end ?? start, start), length);
    textarea.focus();
    textarea.setSelectionRange(start, end);
  }, []);

  const measureTimes = useCallback(() => {
    const textarea = textareaRef.current;
    const mirror = mirrorRef.current;
    if (!textarea || !mirror) return;
    if (!showTimes) {
      mirror.textContent = "";
      return;
    }

    const computed = window.getComputedStyle(textarea);
    mirror.style.width = `${textarea.clientWidth}px`;
    for (const property of MIRROR_STYLE_PROPERTIES) {
      mirror.style[property] = computed[property];
    }
    const computedFontSize = Number.parseFloat(computed.fontSize) || 14;
    const lineHeight = Number.parseFloat(computed.lineHeight) || computedFontSize * 1.7;

    // 在每条已盖时间的条目末尾放一个行高大小的零宽标记，用它的位置确定时间戳的纵坐标
    mirror.textContent = "";
    const markers: Array<{ index: number; marker: HTMLSpanElement }> = [];
    entries.forEach((entry, index) => {
      if (entry.text) mirror.appendChild(document.createTextNode(entry.text));
      if (entry.time != null) {
        const marker = document.createElement("span");
        marker.textContent = "\u200b";
        marker.style.display = "inline-block";
        marker.style.width = "0";
        marker.style.height = `${lineHeight}px`;
        marker.style.verticalAlign = "top";
        marker.style.overflow = "hidden";
        mirror.appendChild(marker);
        markers.push({ index, marker });
      }
      if (index < entries.length - 1) mirror.appendChild(document.createTextNode("\n\n"));
    });

    const mirrorTop = mirror.getBoundingClientRect().top;
    for (const { index, marker } of markers) {
      const target = timeRefs.current[index];
      if (!target) continue;
      const lineTop = marker.getBoundingClientRect().top - mirrorTop;
      const top = lineTop + lineHeight - TIME_FONT_SIZE - TIME_BOTTOM_GAP;
      target.style.top = `${Math.max(0, top)}px`;
    }
  }, [entries, showTimes]);

  const measureTimesRef = useRef(measureTimes);
  measureTimesRef.current = measureTimes;
  const resizeRef = useRef(() => {});
  resizeRef.current = () => resizeTextarea(textareaRef.current);

  useLayoutEffect(() => {
    resizeTextarea(textareaRef.current);
    measureTimes();
  }, [content, fontSize, showTimes, measureTimes]);

  // 切换显示时间戳、窗口宽度变化或字体加载完成时，重新调整输入框高度与时间戳位置
  useEffect(() => {
    const root = rootRef.current;
    if (!root || typeof ResizeObserver === "undefined") return undefined;
    const observer = new ResizeObserver(() => {
      resizeRef.current();
      measureTimesRef.current();
    });
    observer.observe(root);
    return () => observer.disconnect();
  }, []);

  useEffect(() => {
    let cancelled = false;
    void document.fonts?.ready.then(() => {
      if (cancelled) return;
      resizeRef.current();
      measureTimesRef.current();
    });
    return () => {
      cancelled = true;
    };
  }, []);

  // Shift+Enter / 退格删除草稿都会改变条目或需要移动光标，等新内容渲染后再设置选区
  useLayoutEffect(() => {
    resizeTextarea(textareaRef.current);
    const pending = pendingCaretRef.current;
    if (pending) {
      pendingCaretRef.current = null;
      applyCaret(pending);
    }
  }, [entries, applyCaret]);

  // Enter / Shift+Enter 之后等新条目进入 props 再保存，避免保存到按键前的旧内容
  useEffect(() => {
    if (!saveAfterChangeRef.current) return;
    saveAfterChangeRef.current = false;
    onSaveRef.current?.();
  }, [entries]);

  useImperativeHandle(
    ref,
    () => ({
      focus: () => {
        const textarea = textareaRef.current;
        if (!textarea) return;
        textarea.focus();
        const end = textarea.value.length;
        textarea.setSelectionRange(end, end);
      },
      getActiveTextarea: () => {
        const active = document.activeElement;
        if (active instanceof HTMLTextAreaElement && active === textareaRef.current) {
          return active;
        }
        return null;
      },
    }),
    [],
  );

  const handleChange = useCallback(
    (event: ChangeEvent<HTMLTextAreaElement>) => {
      const previous = entriesRef.current;
      const next = applyContentEdit(previous, event.target.value);
      if (next === previous) return;
      entriesRef.current = next;
      onChange(next);
    },
    [onChange],
  );

  const handleKeyDown = useCallback(
    (event: KeyboardEvent<HTMLTextAreaElement>) => {
      // 中文输入法选词/组合期间的按键交给输入法处理，不能被我们拦截
      if (event.nativeEvent.isComposing || event.keyCode === 229) return;

      const textarea = event.currentTarget;
      const currentEntries = entriesRef.current;

      if (event.key === "Enter" && event.shiftKey) {
        event.preventDefault();
        if (disabled) return;
        const index = entryIndexAtOffset(currentEntries, textarea.selectionStart);
        const result = finishEntryAt(currentEntries, index);
        if (result.changed) {
          entriesRef.current = result.entries;
          if (result.focusIndex != null) {
            pendingCaretRef.current = {
              start: entryStartOffset(result.entries, result.focusIndex),
            };
          }
          saveAfterChangeRef.current = true;
          onChange(result.entries);
        } else if (result.focusIndex != null) {
          applyCaret({ start: entryStartOffset(currentEntries, result.focusIndex) });
          onSaveRef.current?.();
        }
        return;
      }

      if (event.key === "Enter" && !event.shiftKey && onSaveRef.current) {
        // 不拦截回车：让浏览器原生插入换行（保留撤销栈），等内容更新后再保存
        saveAfterChangeRef.current = true;
        return;
      }

      if (
        event.key === "Backspace" &&
        !event.altKey &&
        !event.ctrlKey &&
        !event.metaKey &&
        textarea.selectionStart === textarea.selectionEnd
      ) {
        const index = entryIndexAtOffset(currentEntries, textarea.selectionStart);
        const entry = currentEntries[index];
        if (
          index > 0 &&
          entry &&
          entry.text === "" &&
          entry.time == null &&
          textarea.selectionStart === entryStartOffset(currentEntries, index)
        ) {
          // 空的草稿条目上按退格：删掉这条并回到上一条末尾
          event.preventDefault();
          const next = currentEntries.filter((_, itemIndex) => itemIndex !== index);
          entriesRef.current = next;
          const previousEntry = next[index - 1];
          pendingCaretRef.current = {
            start: entryStartOffset(next, index - 1) + (previousEntry?.text.length ?? 0),
          };
          saveAfterChangeRef.current = true;
          onChange(next);
        }
      }
    },
    [applyCaret, disabled, onChange],
  );

  return (
    <div ref={rootRef} className={`entry-editor ${className}`} data-entry-editor="true">
      <div
        className="entry-document"
        style={{ gridTemplateColumns: showTimes ? "minmax(0, 1fr) auto" : "minmax(0, 1fr)" }}
      >
        <div className="entry-text-col">
          <textarea
            ref={textareaRef}
            rows={1}
            value={content}
            onChange={handleChange}
            onKeyDown={handleKeyDown}
            placeholder={placeholder}
            disabled={disabled}
            spellCheck={false}
            className="entry-input"
            style={fontSize ? { fontSize: `${fontSize}px` } : undefined}
          />
          <div ref={mirrorRef} className="entry-mirror" aria-hidden="true" />
        </div>
        {showTimes && (
          <div className="entry-time-col" aria-hidden="true">
            <span className="entry-time entry-time-sizer">{TIME_SAMPLE}</span>
            {entries.map((entry, index) =>
              entry.time != null ? (
                <span
                  key={entry.id}
                  ref={(element) => {
                    timeRefs.current[index] = element;
                  }}
                  className="entry-time"
                  data-entry-time="true"
                >
                  {entry.time}
                </span>
              ) : null,
            )}
          </div>
        )}
      </div>
    </div>
  );
});
