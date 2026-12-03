import React from 'react';

export const StatusBadge: React.FC<{ value: string | null | undefined }> = ({ value }) => {
  if (!value) {
    return <span className="badge badge-neutral">—</span>;
  }

  let cls = 'badge-neutral';
  switch (value) {
    case 'ALLOW':
    case 'SUCCEEDED':
    case 'APPROVED':
    case 'LOW':
    case 'ENABLED':
      cls = 'badge-success';
      break;
    case 'REQUIRE_APPROVAL':
    case 'PENDING_APPROVAL':
    case 'PENDING':
    case 'MEDIUM':
    case 'HIGH':
    case 'EXECUTING':
    case 'VALIDATING':
      cls = 'badge-warning';
      break;
    case 'DENY':
    case 'DENIED':
    case 'FAILED':
    case 'REJECTED':
    case 'EXPIRED':
    case 'CRITICAL':
    case 'DISABLED':
      cls = 'badge-danger';
      break;
    case 'ADMIN':
    case 'OPERATOR':
    case 'APPROVER':
      cls = 'badge-info';
      break;
    default:
      cls = 'badge-neutral';
  }

  return <span className={`badge ${cls}`}>{value}</span>;
};
