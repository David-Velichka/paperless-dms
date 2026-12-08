import React, { useState, useEffect, useCallback, useRef } from 'react';
import { DocumentItem, DocumentStatus, DocumentStatusHistory, ToastMessage } from './types';
import { API } from './services/api';
import { formatStatus, getDocStatus } from './utils/formatters';
import { Header } from './components/Header';
import { StatsGrid } from './components/StatsGrid';
import { ActionBar } from './components/ActionBar';
import { DocumentTable } from './components/DocumentTable';
import { UploadModal } from './components/UploadModal';
import { DetailModal } from './components/DetailModal';
import { DeleteModal } from './components/DeleteModal';
import { ToastContainer } from './components/ToastContainer';

export const App: React.FC = () => {
  const [isOnline, setIsOnline] = useState<boolean>(true);
  const [documents, setDocuments] = useState<DocumentItem[]>([]);
  const [searchQuery, setSearchQuery] = useState<string>('');
  const [selectedStatus, setSelectedStatus] = useState<string>('ALL');

  // Modals state
  const [isUploadOpen, setIsUploadOpen] = useState<boolean>(false);
  const [selectedDoc, setSelectedDoc] = useState<DocumentItem | null>(null);
  const [history, setHistory] = useState<DocumentStatusHistory[]>([]);
  const [isLoadingHistory, setIsLoadingHistory] = useState<boolean>(false);
  const [docToDelete, setDocToDelete] = useState<DocumentItem | null>(null);

  // Toasts
  const [toasts, setToasts] = useState<ToastMessage[]>([]);

  const addToast = useCallback((message: string, type: 'success' | 'error' = 'success') => {
    const id = Date.now() + Math.random();
    setToasts((prev) => [...prev, { id, message, type }]);

    setTimeout(() => {
      setToasts((prev) => prev.filter((t) => t.id !== id));
    }, 4000);
  }, []);

  // Latest search term, used to drop responses of older requests
  const latestQuery = useRef<string>('');

  const loadDocuments = useCallback(async (query: string = '', silent: boolean = false) => {
    latestQuery.current = query;
    const online = await API.checkHealth();
    setIsOnline(online);

    try {
      const docs = await API.getDocuments(query);
      if (query === latestQuery.current) {
        setDocuments(docs);
      }
    } catch (err: unknown) {
      if (!silent) {
        const msg = err instanceof Error ? err.message : 'Failed to fetch documents';
        addToast(msg, 'error');
      }
    }
  }, [addToast]);

  // Reload the list every 5 seconds while OCR or the summary is still running for a listed document
  const isProcessingRunning = documents.some((doc) => {
    const status = getDocStatus(doc);
    return status === 'RECEIVED' || status === 'PROCESSING' || status === 'SUMMARIZING';
  });
  const isModalOpen = isUploadOpen || selectedDoc !== null || docToDelete !== null;

  useEffect(() => {
    if (!isProcessingRunning || isModalOpen) return;

    const timer = setInterval(() => {
      loadDocuments(searchQuery, true);
    }, 5000);
    return () => clearInterval(timer);
  }, [isProcessingRunning, isModalOpen, searchQuery, loadDocuments]);

  // The open details dialog also follows OCR and summary: reload its document and history every 5 seconds
  const openDocId = selectedDoc ? selectedDoc.id : null;
  // Id of the document in the open dialog, read by async handlers so a late answer cannot reopen a closed dialog
  const openDocIdRef = useRef<number | null>(null);
  openDocIdRef.current = openDocId;
  const openDocStatus = selectedDoc ? getDocStatus(selectedDoc) : null;
  const isOpenDocProcessingRunning =
    openDocStatus === 'RECEIVED' || openDocStatus === 'PROCESSING' || openDocStatus === 'SUMMARIZING';

  useEffect(() => {
    if (openDocId === null || !isOpenDocProcessingRunning) return;

    // Set to true when the dialog closes or switches, so a late answer is ignored and cannot reopen it
    let cancelled = false;
    const timer = setInterval(async () => {
      try {
        const [doc, hist] = await Promise.all([
          API.getDocumentById(openDocId),
          API.getDocumentHistory(openDocId)
        ]);
        if (!cancelled) {
          setSelectedDoc(doc);
          setHistory(hist);
        }
      } catch {
        // The next interval tries again
      }
    }, 5000);
    return () => {
      cancelled = true;
      clearInterval(timer);
    };
  }, [openDocId, isOpenDocProcessingRunning]);

  // Debounce search query changes
  useEffect(() => {
    const handler = setTimeout(() => {
      loadDocuments(searchQuery);
    }, 250);

    return () => {
      clearTimeout(handler);
    };
  }, [searchQuery, loadDocuments]);

  const handleSearchChange = useCallback((query: string) => {
    setSearchQuery(query);
  }, []);

  const handleOpenUpload = useCallback(() => {
    setIsUploadOpen(true);
  }, []);

  const handleUploadSubmit = useCallback(async (file: File, title: string) => {
    if (!file.name.toLowerCase().endsWith('.pdf')) {
      addToast('Invalid file format. Only PDF documents are supported.', 'error');
      return;
    }

    if (file.size > 50 * 1024 * 1024) {
      addToast('File size exceeds the 50 MB limit.', 'error');
      return;
    }

    try {
      const uploaded = await API.uploadDocument(file, title);
      addToast(`Document "${uploaded.title || uploaded.originalFilename}" uploaded successfully! Text recognition is running, the content is searchable in a few seconds.`);
      await loadDocuments(searchQuery);
    } catch (err: unknown) {
      const msg = err instanceof Error ? err.message : 'Failed to upload document';
      addToast(msg, 'error');
      throw err;
    }
  }, [addToast, loadDocuments, searchQuery]);

  const handleViewDetails = useCallback(async (docId: number) => {
    try {
      const doc = await API.getDocumentById(docId);
      setSelectedDoc(doc);
      setIsLoadingHistory(true);
      try {
        const hist = await API.getDocumentHistory(docId);
        setHistory(hist);
      } catch {
        setHistory([]);
      } finally {
        setIsLoadingHistory(false);
      }
    } catch (err: unknown) {
      const msg = err instanceof Error ? err.message : 'Error loading document details';
      addToast(msg, 'error');
    }
  }, [addToast]);

  const handleUpdateStatus = useCallback(async (
    docId: number,
    targetStatus: DocumentStatus,
    comment: string
  ) => {
    try {
      const updated = await API.updateDocumentStatus(docId, targetStatus, comment);
      addToast(`Document status transitioned to ${formatStatus(updated.status)}`);
      // Refresh the document view, but only if the dialog still shows this document (it may have been closed)
      const doc = await API.getDocumentById(docId);
      const hist = await API.getDocumentHistory(docId);
      if (openDocIdRef.current === docId) {
        setSelectedDoc(doc);
        setHistory(hist);
      }
      // Refresh list
      await loadDocuments(searchQuery);
    } catch (err: unknown) {
      const msg = err instanceof Error ? err.message : 'Status transition rejected';
      addToast(msg, 'error');
      throw err;
    }
  }, [addToast, loadDocuments, searchQuery]);

  const handleUpdateTitle = useCallback(async (docId: number, title: string) => {
    try {
      const updated = await API.updateDocumentTitle(docId, title);
      addToast(`Title changed to "${updated.title}"`);
      if (openDocIdRef.current === docId) {
        setSelectedDoc(updated);
      }
      await loadDocuments(searchQuery);
    } catch (err: unknown) {
      const msg = err instanceof Error ? err.message : 'Title update failed';
      addToast(msg, 'error');
      throw err;
    }
  }, [addToast, loadDocuments, searchQuery]);

  const handleDeleteRequest = useCallback((doc: DocumentItem) => {
    setDocToDelete(doc);
  }, []);

  const handleConfirmDelete = useCallback(async (docId: number) => {
    try {
      await API.deleteDocument(docId);
      addToast(`Document #${docId} deleted successfully`);
      await loadDocuments(searchQuery);
    } catch (err: unknown) {
      const msg = err instanceof Error ? err.message : 'Failed to delete document';
      addToast(msg, 'error');
      throw err;
    }
  }, [addToast, loadDocuments, searchQuery]);

  return (
    <>
      <Header isOnline={isOnline} />

      <main className="main">
        <div className="container">
          <StatsGrid documents={documents} />

          <ActionBar
            onSearchChange={handleSearchChange}
            selectedStatus={selectedStatus}
            onStatusChange={setSelectedStatus}
            onOpenUpload={handleOpenUpload}
          />

          <DocumentTable
            documents={documents}
            selectedStatus={selectedStatus}
            onViewDetails={handleViewDetails}
            onDeleteDoc={handleDeleteRequest}
          />
        </div>
      </main>

      {/* Modals */}
      <UploadModal
        isOpen={isUploadOpen}
        onClose={() => setIsUploadOpen(false)}
        onUpload={handleUploadSubmit}
      />

      <DetailModal
        document={selectedDoc}
        history={history}
        isLoadingHistory={isLoadingHistory}
        onClose={() => setSelectedDoc(null)}
        onUpdateStatus={handleUpdateStatus}
        onUpdateTitle={handleUpdateTitle}
      />

      <DeleteModal
        document={docToDelete}
        onClose={() => setDocToDelete(null)}
        onConfirm={handleConfirmDelete}
      />

      <ToastContainer toasts={toasts} />
    </>
  );
};

export default App;
