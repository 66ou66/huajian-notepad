export interface NoteEntry {
  text: string;
  time: string | null;
}

export interface NoteMetadata {
  id: string;
  title: string;
  fileName: string;
  category: string;
  createdAt: string;
  updatedAt: string;
  wordCount: number;
  preview: string;
  entries?: NoteEntry[];
}

export interface Note extends Omit<NoteMetadata, "preview"> {
  content: string;
}

export interface SaveNoteRequest {
  title: string;
  content: string;
  category: string;
  entries?: NoteEntry[];
}

export interface ExternalFile {
  id: string;
  title: string;
  filePath: string;
}