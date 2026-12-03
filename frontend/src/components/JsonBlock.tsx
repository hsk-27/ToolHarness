import React from 'react';

export const JsonBlock: React.FC<{ raw: string | null | undefined }> = ({ raw }) => {
  if (!raw) {
    return <pre className="code-block">—</pre>;
  }
  let formatted = raw;
  try {
    formatted = JSON.stringify(JSON.parse(raw), null, 2);
  } catch {
    formatted = raw;
  }
  return <pre className="code-block">{formatted}</pre>;
};

export function formatTimestamp(iso: string | null | undefined): string {
  if (!iso) return '—';
  try {
    return new Date(iso).toLocaleString();
  } catch {
    return iso;
  }
}
