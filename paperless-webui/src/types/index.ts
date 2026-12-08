export type DocumentStatus = 'RECEIVED' | 'PROCESSING' | 'SUMMARIZING' | 'REVIEW_PENDING' | 'COMPLETED' | 'REJECTED';

export interface DocumentItem {
  id: number;
  version?: number;
  title: string | null;
  originalFilename: string;
  fileSize: number;
  contentType?: string;
  createdAt: string;
  modifiedAt?: string;
  currentStatus?: DocumentStatus;
  ocrText?: string | null;
  summary?: string | null;
}

export interface DocumentStatusHistory {
  id: number;
  documentId: number;
  status: DocumentStatus;
  timestamp: string;
  comment?: string;
}

export interface ToastMessage {
  id: number;
  message: string;
  type: 'success' | 'error';
}

export interface ProblemDetail {
  type?: string;
  title?: string;
  status?: number;
  detail?: string;
  instance?: string;
  invalidParams?: Record<string, string>;
  message?: string;
  error?: string;
  timestamp?: string;
  [key: string]: unknown;
}
