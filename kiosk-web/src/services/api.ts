import {
  AdminOverviewResponse,
  ApprovalMethod,
  AuditEvent,
  AuthResponse,
  BiometricEnrollmentStatus,
  Dispute,
  DisputeDetail,
  KycStatusResponse,
  MerchantProfileResponse,
  PaymentRequestView,
  ProviderReconciliationRun,
  TransactionView,
  UserRole,
  UserSummary,
  VerificationOutcomeResponse,
  WalletSummary,
  WebhookDelivery,
  WebhookEndpointView
} from '../types/payo';

const API_BASE = import.meta.env.VITE_API_BASE_URL ?? 'http://localhost:8080';

export class ApiClientError extends Error {
  readonly status: number;
  readonly code: string;

  constructor(status: number, code: string, message: string) {
    super(message);
    this.status = status;
    this.code = code;
  }
}

async function request<T>(
  path: string,
  options: RequestInit = {},
  token?: string | null
): Promise<T> {
  const headers = new Headers(options.headers);
  if (!headers.has('Content-Type') && options.body) {
    headers.set('Content-Type', 'application/json');
  }
  if (token) {
    headers.set('Authorization', `Bearer ${token}`);
  }

  const res = await fetch(`${API_BASE}${path}`, {
    ...options,
    headers
  });

  if (!res.ok) {
    let code = `HTTP_${res.status}`;
    let message = `Request failed (${res.status})`;
    try {
      const payload = (await res.json()) as { code?: string; message?: string };
      if (payload.code) code = payload.code;
      if (payload.message) message = payload.message;
    } catch {
      // Ignore JSON parse failures on empty error responses
    }
    throw new ApiClientError(res.status, code, message);
  }

  if (res.status === 204) {
    return undefined as T;
  }
  return (await res.json()) as T;
}

export const payoApi = {
  login(email: string, password: string): Promise<AuthResponse> {
    return request('/api/v1/auth/login', {
      method: 'POST',
      body: JSON.stringify({ email, password })
    });
  },

  register(payload: {
    fullName: string;
    email: string;
    phone?: string;
    password: string;
    role: Exclude<UserRole, 'ADMIN'>;
    businessName?: string;
    pin?: string;
  }): Promise<AuthResponse> {
    return request('/api/v1/auth/register', {
      method: 'POST',
      body: JSON.stringify(payload)
    });
  },

  me(token: string): Promise<UserSummary> {
    return request('/api/v1/auth/me', {}, token);
  },

  getWallet(token: string): Promise<WalletSummary> {
    return request('/api/v1/wallet', {}, token);
  },

  sandboxTopup(token: string, amountMinor: number): Promise<WalletSummary> {
    return request('/api/v1/wallet/sandbox-topup', {
      method: 'POST',
      body: JSON.stringify({ amountMinor })
    }, token);
  },

  getCustomerTransactions(token: string): Promise<{ content: TransactionView[] }> {
    return request('/api/v1/wallet/transactions?size=30', {}, token);
  },

  listPendingRequests(token: string): Promise<PaymentRequestView[]> {
    return request('/api/v1/payment-requests/pending', {}, token);
  },

  approveRequest(
    token: string,
    requestId: string,
    idempotencyKey: string,
    approvalMethod: ApprovalMethod,
    pin?: string
  ): Promise<TransactionView> {
    return request(`/api/v1/payment-requests/${requestId}/approve`, {
      method: 'POST',
      headers: { 'Idempotency-Key': idempotencyKey },
      body: JSON.stringify({ approvalMethod, pin: pin || undefined })
    }, token);
  },

  declineRequest(token: string, requestId: string, reason?: string): Promise<PaymentRequestView> {
    return request(`/api/v1/payment-requests/${requestId}/decline`, {
      method: 'POST',
      body: JSON.stringify({ reason })
    }, token);
  },

  getMerchantProfile(token: string): Promise<MerchantProfileResponse> {
    return request('/api/v1/merchant/profile', {}, token);
  },

  createPaymentRequest(
    token: string,
    payload: { amountMinor: number; currency: string; description: string; kioskId?: string; providerCode?: string }
  ): Promise<PaymentRequestView> {
    return request('/api/v1/merchant/payment-requests', {
      method: 'POST',
      body: JSON.stringify({ ...payload, verificationMode: 'NON_FACE_FALLBACK' })
    }, token);
  },

  listProviders(token: string): Promise<string[]> {
    return request('/api/v1/providers', {}, token);
  },

  listMerchantRequests(token: string): Promise<PaymentRequestView[]> {
    return request('/api/v1/merchant/payment-requests', {}, token);
  },

  cancelPaymentRequest(token: string, requestId: string): Promise<PaymentRequestView> {
    return request(`/api/v1/payment-requests/${requestId}/cancel`, { method: 'POST' }, token);
  },

  listMerchantTransactions(token: string): Promise<{ content: TransactionView[] }> {
    return request('/api/v1/merchant/transactions?size=30', {}, token);
  },

  issueRefund(
    token: string,
    transactionId: string,
    idempotencyKey: string,
    amountMinor: number,
    reason: string
  ): Promise<unknown> {
    return request(`/api/v1/merchant/transactions/${transactionId}/refund`, {
      method: 'POST',
      headers: { 'Idempotency-Key': idempotencyKey },
      body: JSON.stringify({ amountMinor, reason })
    }, token);
  },

  listWebhooks(token: string): Promise<WebhookEndpointView[]> {
    return request('/api/v1/merchant/webhooks', {}, token);
  },

  registerWebhook(token: string, targetUrl: string): Promise<WebhookEndpointView> {
    return request('/api/v1/merchant/webhooks', {
      method: 'POST',
      body: JSON.stringify({ targetUrl })
    }, token);
  },

  listWebhookDeliveries(token: string): Promise<WebhookDelivery[]> {
    return request('/api/v1/merchant/webhooks/deliveries', {}, token);
  },

  getAdminOverview(token: string): Promise<AdminOverviewResponse> {
    return request('/api/v1/admin/overview', {}, token);
  },

  getAuditEvents(token: string): Promise<{ content: AuditEvent[] }> {
    return request('/api/v1/admin/audit-events?size=40', {}, token);
  },

  updateUserStatus(token: string, userId: string, status: 'ACTIVE' | 'SUSPENDED'): Promise<unknown> {
    return request(`/api/v1/admin/users/${userId}/status`, {
      method: 'PATCH',
      body: JSON.stringify({ status })
    }, token);
  },

  reconcileTransaction(token: string, txId: string, succeeded: boolean, reason: string): Promise<TransactionView> {
    return request(`/api/v1/admin/transactions/${txId}/reconcile`, {
      method: 'POST',
      body: JSON.stringify({ succeeded, reason })
    }, token);
  },

  getBiometricStatus(token: string): Promise<BiometricEnrollmentStatus> {
    return request('/api/v1/biometric/enrollment', {}, token);
  },

  enrollBiometric(
    token: string,
    payload: { consentAccepted: boolean; consentVersion: string; sampleFrames: string[] }
  ): Promise<BiometricEnrollmentStatus> {
    return request('/api/v1/biometric/enrollment', {
      method: 'POST',
      body: JSON.stringify(payload)
    }, token);
  },

  revokeBiometric(token: string): Promise<BiometricEnrollmentStatus> {
    return request('/api/v1/biometric/enrollment', { method: 'DELETE' }, token);
  },

  setFaceAutoApproval(token: string, enabled: boolean): Promise<BiometricEnrollmentStatus> {
    return request('/api/v1/biometric/auto-approval', {
      method: 'PUT',
      body: JSON.stringify({ enabled })
    }, token);
  },

  verifyPaymentRequestFace(
    token: string,
    requestId: string,
    frames: string[]
  ): Promise<VerificationOutcomeResponse> {
    return request(`/api/v1/payment-requests/${requestId}/verification`, {
      method: 'POST',
      body: JSON.stringify({ frames })
    }, token);
  },

  getKycStatus(token: string): Promise<KycStatusResponse> {
    return request('/api/v1/kyc/status', {}, token);
  },

  verifySandboxKyc(
    token: string,
    payload: { verificationType: 'AADHAAR_OTP_SANDBOX' | 'PAN_SANDBOX'; documentInput: string; otpCode?: string }
  ): Promise<KycStatusResponse> {
    return request('/api/v1/kyc/sandbox-verify', {
      method: 'POST',
      body: JSON.stringify(payload)
    }, token);
  },

  listDisputes(token: string): Promise<Dispute[]> {
    return request('/api/v1/disputes', {}, token);
  },

  openDispute(
    token: string,
    payload: { transactionId: string; reasonCode: string; description: string }
  ): Promise<DisputeDetail> {
    return request('/api/v1/disputes', {
      method: 'POST',
      body: JSON.stringify(payload)
    }, token);
  },

  addDisputeMessage(token: string, disputeId: string, message: string): Promise<DisputeDetail> {
    return request(`/api/v1/disputes/${disputeId}/messages`, {
      method: 'POST',
      body: JSON.stringify({ message })
    }, token);
  },

  resolveDispute(
    token: string,
    disputeId: string,
    refundCustomer: boolean,
    resolutionNotes: string
  ): Promise<DisputeDetail> {
    return request(`/api/v1/admin/disputes/${disputeId}/resolve`, {
      method: 'POST',
      body: JSON.stringify({ refundCustomer, resolutionNotes })
    }, token);
  },

  runReconciliation(token: string): Promise<ProviderReconciliationRun> {
    return request('/api/v1/admin/reconciliation/run', { method: 'POST' }, token);
  },

  listReconciliationRuns(token: string): Promise<ProviderReconciliationRun[]> {
    return request('/api/v1/admin/reconciliation/runs', {}, token);
  }
};
