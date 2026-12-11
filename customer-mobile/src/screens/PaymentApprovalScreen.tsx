import React, { useState } from 'react';
import { Pressable, StyleSheet, Switch, Text, TextInput, View } from 'react-native';
import { ApprovalMethod, formatMoney, PaymentRequestView } from '../types/payo';
import { MobileApiError, mobileApi } from '../services/api';

interface PaymentApprovalScreenProps {
  token: string;
  request: PaymentRequestView;
  onCompleted: (message: string) => void;
  onBack: () => void;
}

export function PaymentApprovalScreen({
  token,
  request,
  onCompleted,
  onBack
}: PaymentApprovalScreenProps) {
  const [usePinFallback, setUsePinFallback] = useState(true);
  const [pin, setPin] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function handleApprove() {
    setError(null);
    setBusy(true);
    try {
      const method: ApprovalMethod = usePinFallback
        ? 'PIN_FALLBACK'
        : request.verificationMode === 'FACE_ASSISTED'
          ? 'FACE_PLUS_APP'
          : 'APP_SESSION';
      const idempotencyKey = `mob-${request.id}-${Date.now()}`;
      const tx = await mobileApi.approveRequest(
        token,
        request.id,
        idempotencyKey,
        method,
        usePinFallback ? pin : undefined
      );
      if (tx.status === 'PENDING_RECONCILIATION') {
        onCompleted(`Payment ${tx.referenceCode} is PENDING_RECONCILIATION. Check status before assuming success.`);
      } else {
        onCompleted(`Payment ${tx.referenceCode} ${tx.status}`);
      }
    } catch (err) {
      setError(err instanceof MobileApiError ? `${err.code}: ${err.message}` : 'Approval failed');
    } finally {
      setBusy(false);
    }
  }

  async function handleDecline() {
    setError(null);
    setBusy(true);
    try {
      await mobileApi.declineRequest(token, request.id, 'Declined in mobile app');
      onCompleted(`Declined ${request.publicId}`);
    } catch (err) {
      setError(err instanceof MobileApiError ? err.message : 'Decline failed');
    } finally {
      setBusy(false);
    }
  }

  return (
    <View style={styles.container}>
      <View style={styles.card}>
        <Text style={styles.badge}>EXPLICIT AUTHORIZATION REQUIRED</Text>
        <Text style={styles.merchant}>{request.merchantName}</Text>
        <Text style={styles.amount}>{formatMoney(request.amountMinor, request.currency)}</Text>
        <Text style={styles.meta}>Request ID: {request.publicId}</Text>
        <Text style={styles.meta}>Description: {request.description}</Text>
        <Text style={styles.meta}>
          Expires: {new Date(request.expiresAt).toLocaleTimeString()}
        </Text>
        <Text style={styles.notice}>
          Face recognition is only an assistive signal and never authorizes a payment on its own.
        </Text>

        <View style={styles.switchRow}>
          <Text style={styles.switchLabel}>Require Fallback PIN Verification</Text>
          <Switch value={usePinFallback} onValueChange={setUsePinFallback} />
        </View>

        {usePinFallback ? (
          <TextInput
            style={styles.input}
            placeholder="Enter 4-6 digit PIN"
            value={pin}
            onChangeText={setPin}
            keyboardType="numeric"
            secureTextEntry
          />
        ) : null}

        {error ? <Text style={styles.error}>{error}</Text> : null}

        <Pressable
          accessibilityRole="button"
          disabled={busy}
          onPress={() => void handleApprove()}
          style={styles.approveBtn}
        >
          <Text style={styles.approveText}>{busy ? 'Processing...' : 'Approve Payment'}</Text>
        </Pressable>

        <Pressable
          accessibilityRole="button"
          disabled={busy}
          onPress={() => void handleDecline()}
          style={styles.declineBtn}
        >
          <Text style={styles.declineText}>Decline</Text>
        </Pressable>

        <Pressable onPress={onBack} style={styles.backLink}>
          <Text style={styles.backText}>Back to Wallet</Text>
        </Pressable>
      </View>
    </View>
  );
}

const styles = StyleSheet.create({
  container: { flex: 1, padding: 16, justifyContent: 'center', backgroundColor: '#f4f6f9' },
  card: {
    backgroundColor: '#fff',
    borderRadius: 12,
    borderWidth: 1,
    borderColor: '#dde3ea',
    padding: 20,
    gap: 10
  },
  badge: {
    alignSelf: 'flex-start',
    backgroundColor: '#fef3c7',
    color: '#92400e',
    fontSize: 11,
    fontWeight: '700',
    paddingHorizontal: 8,
    paddingVertical: 4,
    borderRadius: 999
  },
  merchant: { fontSize: 22, fontWeight: '800', color: '#102033' },
  amount: { fontSize: 30, fontWeight: '800', color: '#0b6e69' },
  meta: { fontSize: 13, color: '#5c6d80' },
  notice: { fontSize: 12, color: '#475569', backgroundColor: '#f8fafc', padding: 10, borderRadius: 8 },
  switchRow: { flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center' },
  switchLabel: { fontWeight: '600', color: '#102033' },
  input: {
    borderWidth: 1,
    borderColor: '#dde3ea',
    borderRadius: 8,
    padding: 12,
    backgroundColor: '#fff'
  },
  error: { color: '#b91c1c', fontWeight: '600' },
  approveBtn: { backgroundColor: '#0b6e69', padding: 14, borderRadius: 8, alignItems: 'center' },
  approveText: { color: '#fff', fontWeight: '700', fontSize: 15 },
  declineBtn: {
    backgroundColor: '#fee2e2',
    padding: 12,
    borderRadius: 8,
    alignItems: 'center'
  },
  declineText: { color: '#b91c1c', fontWeight: '700' },
  backLink: { alignItems: 'center', paddingTop: 6 },
  backText: { color: '#5c6d80', fontWeight: '600' }
});
