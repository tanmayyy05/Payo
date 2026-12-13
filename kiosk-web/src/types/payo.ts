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
  merchantId?: string | null;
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

export type PaymentRequestStatus =
  | 'CREATED'
  | 'VERIFYING'
  | 'AWAITING_APPROVAL'
  | 'PROCESSING'
  | 'SUCCEEDED'
  | 'FAILED'
  | 'DECLINED'
  | 'CANCELLED'
  | 'EXPIRED'
  | 'PENDING_RECONCILIATION';

export type VerificationMode = 'NON_FACE_FALLBACK' | 'FACE_ASSISTED';
export type ApprovalMethod = 'APP_SESSION' | 'PIN_FALLBACK' | 'PASSKEY_FALLBACK' | 'FACE_PLUS_APP';

export interface PaymentRequestView {
  id: string;
  publicId: string;
  merchantId: string;
  merchantPublicId?: string;
  merchantName: string;
  kioskId?: string | null;
  amountMinor: number;
  currency: string;
  description: string;
  status: PaymentRequestStatus;
  verificationMode: VerificationMode;
  preferredProviderCode?: string;
  expiresAt: string;
  createdAt: string;
  transactionId?: string | null;
}

export interface TransactionView {
  id: string;
  referenceCode: string;
  paymentRequestId: string;
  customerUserId: string;
  merchantId: string;
  merchantName: string;
  amountMinor: number;
  refundedMinor: number;
  currency: string;
  providerCode: string;
  providerReference?: string;
  status: 'SUCCEEDED' | 'FAILED' | 'PENDING_RECONCILIATION' | 'REFUNDED' | 'PARTIALLY_REFUNDED';
  ledgerTransactionId?: string | null;
  failureReason?: string | null;
  createdAt: string;
}

export interface Kiosk {
  id: string;
  merchantId: string;
  deviceLabel: string;
  deviceCode: string;
  status: string;
  lastSeenAt?: string;
}

export interface MerchantProfileResponse {
  merchantId: string;
  publicId: string;
  businessName: string;
  kybStatus: string;
  status: string;
  settlementBalanceMinor: number;
  currency: string;
  kiosks: Kiosk[];
}

export interface WebhookEndpointView {
  id: string;
  targetUrl: string;
  signingSecretMasked: string;
  status: string;
  createdAt: string;
}

export interface WebhookDelivery {
  id: string;
  webhookEndpointId: string;
  eventType: string;
  payloadJson: string;
  signatureHeader: string;
  deliveryStatus: string;
  attemptCount: number;
  createdAt: string;
}

export interface AuditEvent {
  id: string;
  actorUserId?: string;
  actorRole?: string;
  eventType: string;
  targetType: string;
  targetId?: string;
  outcome: string;
  summary: string;
  createdAt: string;
}

export interface AdminOverviewResponse {
  liveModeEnabled: boolean;
  ledgerBalanced: boolean;
  totalUsers: number;
  totalMerchants: number;
  totalTransactions: number;
  users: Array<{
    id: string;
    publicId: string;
    fullName: string;
    email: string;
    role: UserRole;
    status: 'ACTIVE' | 'SUSPENDED';
    kycStatus: string;
    createdAt: string;
  }>;
  merchants: Array<{
    id: string;
    publicId: string;
    businessName: string;
    kybStatus: string;
    status: string;
  }>;
  recentTransactions: TransactionView[];
}

export interface BiometricEnrollmentStatus {
  enrolled: boolean;
  consentVersion?: string | null;
  status: 'NOT_ENROLLED' | 'ACTIVE' | 'REVOKED';
  enrolledAt?: string | null;
  revokedAt?: string | null;
  faceAutoApprovalEnabled: boolean;
  faceAutoApprovalLimitMinor: number;
}

export interface VerificationOutcomeResponse {
  verificationSessionId: string;
  paymentRequestId: string;
  result: 'MATCH' | 'NO_MATCH' | 'LIVENESS_FAILED' | 'UNCERTAIN' | 'SERVICE_UNAVAILABLE';
  livenessResult: string;
  modelVersion: string;
  message: string;
  paymentRequestStatus: PaymentRequestStatus;
  autoApprovalApplied: boolean;
  transactionStatus?: TransactionView['status'] | null;
}

export interface Dispute {
  id: string;
  referenceCode: string;
  transactionId: string;
  reasonCode: string;
  description: string;
  amountMinor: number;
  currency: string;
  status: string;
  resolutionNotes?: string | null;
  createdAt: string;
}

export interface DisputeMessage {
  id: string;
  senderRole: string;
  message: string;
  createdAt: string;
}

export interface DisputeDetail {
  dispute: Dispute;
  messages: DisputeMessage[];
}

export interface KycStatusResponse {
  currentKycStatus: string;
  history: Array<{
    id: string;
    verificationType: string;
    maskedReference: string;
    status: string;
    providerReference: string;
    createdAt: string;
  }>;
}

export interface ProviderReconciliationRun {
  id: string;
  providerCode: string;
  checkedCount: number;
  reconciledCount: number;
  ledgerBalanced: boolean;
  summary: string;
  createdAt: string;
}

export function formatMoney(amountMinor: number, currency = 'INR'): string {
  return new Intl.NumberFormat('en-IN', {
    style: 'currency',
    currency,
    minimumFractionDigits: 2
  }).format(amountMinor / 100);
}
