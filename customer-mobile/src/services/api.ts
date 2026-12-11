import {
  ApprovalMethod,
  AuthResponse,
  BiometricEnrollmentStatus,
  PaymentRequestView,
  TransactionView,
  UserSummary,
  WalletSummary
} from '../types/payo';

const DEFAULT_API_BASE = 'http://10.0.2.2:8080';

export class MobileApiError extends Error {
  readonly status: number;
  readonly code: string;

  constructor(status: number, code: string, message: string) {
    super(message);
    this.status = status;
    this.code = code;
  }
}

export function createMobileApi(baseUrl = DEFAULT_API_BASE) {
  async function request<T>(
    path: string,
    options: RequestInit = {},
    token?: string | null
  ): Promise<T> {
    const headers: Record<string, string> = {
      ...((options.headers as Record<string, string> | undefined) ?? {})
    };
    if (options.body && !headers['Content-Type']) {
      headers['Content-Type'] = 'application/json';
    }
    if (token) {
      headers.Authorization = `Bearer ${token}`;
    }

    const res = await fetch(`${baseUrl}${path}`, { ...options, headers });
    if (!res.ok) {
      let code = `HTTP_${res.status}`;
      let message = `Request failed (${res.status})`;
      try {
        const payload = (await res.json()) as { code?: string; message?: string };
        if (payload.code) code = payload.code;
        if (payload.message) message = payload.message;
      } catch {
        // Ignore parse failures on empty responses
      }
      throw new MobileApiError(res.status, code, message);
    }
    if (res.status === 204) {
      return undefined as T;
    }
    return (await res.json()) as T;
  }

  return {
    login(email: string, password: string): Promise<AuthResponse> {
      return request('/api/v1/auth/login', {
        method: 'POST',
        body: JSON.stringify({ email, password })
      });
    },

    registerCustomer(payload: {
      fullName: string;
      email: string;
      password: string;
      pin?: string;
    }): Promise<AuthResponse> {
      return request('/api/v1/auth/register', {
        method: 'POST',
        body: JSON.stringify({ ...payload, role: 'CUSTOMER' })
      });
    },

    me(token: string): Promise<UserSummary> {
      return request('/api/v1/auth/me', {}, token);
    },

    getWallet(token: string): Promise<WalletSummary> {
      return request('/api/v1/wallet', {}, token);
    },

    sandboxTopup(token: string, amountMinor: number): Promise<WalletSummary> {
      return request(
        '/api/v1/wallet/sandbox-topup',
        { method: 'POST', body: JSON.stringify({ amountMinor }) },
        token
      );
    },

    getTransactions(token: string): Promise<{ content: TransactionView[] }> {
      return request('/api/v1/wallet/transactions?size=30', {}, token);
    },

    getPendingRequests(token: string): Promise<PaymentRequestView[]> {
      return request('/api/v1/payment-requests/pending', {}, token);
    },

    getRequest(token: string, requestId: string): Promise<PaymentRequestView> {
      return request(`/api/v1/payment-requests/${requestId}`, {}, token);
    },

    approveRequest(
      token: string,
      requestId: string,
      idempotencyKey: string,
      approvalMethod: ApprovalMethod,
      pin?: string
    ): Promise<TransactionView> {
      return request(
        `/api/v1/payment-requests/${requestId}/approve`,
        {
          method: 'POST',
          headers: { 'Idempotency-Key': idempotencyKey },
          body: JSON.stringify({ approvalMethod, pin: pin || undefined })
        },
        token
      );
    },

    declineRequest(token: string, requestId: string, reason?: string): Promise<PaymentRequestView> {
      return request(
        `/api/v1/payment-requests/${requestId}/decline`,
        { method: 'POST', body: JSON.stringify({ reason }) },
        token
      );
    },

    getBiometricStatus(token: string): Promise<BiometricEnrollmentStatus> {
      return request('/api/v1/biometric/enrollment', {}, token);
    },

    enrollBiometric(
      token: string,
      payload: {
        consentAccepted: boolean;
        consentVersion: string;
        sampleFrames?: string[];
      }
    ): Promise<BiometricEnrollmentStatus> {
      return request(
        '/api/v1/biometric/enrollment',
        { method: 'POST', body: JSON.stringify(payload) },
        token
      );
    },

    revokeBiometric(token: string): Promise<BiometricEnrollmentStatus> {
      return request('/api/v1/biometric/enrollment', { method: 'DELETE' }, token);
    }
  };
}

export const mobileApi = createMobileApi();
