package com.huajian.notepad;

/** 列表展示用的一行数据：索引 + 原条目 + 拆分出的标题/正文。 */
final class NoteRow {

    final int index;
    final EntryStore.Entry entry;
    final String title;
    final String body;

    NoteRow(int index, EntryStore.Entry entry, String title, String body) {
        this.index = index;
        this.entry = entry;
        this.title = title;
        this.body = body;
    }
}
