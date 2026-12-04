export type UserRole = 'CUSTOMER' | 'MERCHANT' | 'ADMIN';

export interface UserSummary {
  id: string;
  publicId: string;
  fullName: string;
  email: string;
  role: UserRole;
  status: 'ACTIVE' | 'SUSPENDED';
  countryCode: string;
  kycStatus: string;
}

export interface AuthResponse {
  accessToken: string;
  tokenType: string;
  expiresInSeconds: number;
  user: UserSummary;
}

export interface WalletSummary {
  accountId: string;
  balanceMinor: number;
  currency: string;
  status: string;
  simulated: boolean;
}

export type ApprovalMethod = 'APP_SESSION' | 'PIN_FALLBACK' | 'PASSKEY_FALLBACK' | 'FACE_PLUS_APP';

export interface PaymentRequestView {
  id: string;
  publicId: string;
  merchantId: string;
  merchantName: string;
  amountMinor: number;
  currency: string;
  description: string;
  status: string;
  verificationMode: 'NON_FACE_FALLBACK' | 'FACE_ASSISTED';
  expiresAt: string;
  createdAt: string;
}

export interface TransactionView {
  id: string;
  referenceCode: string;
  paymentRequestId: string;
  merchantName: string;
  amountMinor: number;
  refundedMinor: number;
  currency: string;
  status: string;
  createdAt: string;
}

export interface BiometricEnrollmentStatus {
  enrolled: boolean;
  consentVersion?: string | null;
  status: 'NOT_ENROLLED' | 'ACTIVE' | 'REVOKED';
  enrolledAt?: string | null;
  revokedAt?: string | null;
}

export function formatMoney(amountMinor: number, currency = 'INR'): string {
  return `${currency} ${(amountMinor / 100).toFixed(2)}`;
}
