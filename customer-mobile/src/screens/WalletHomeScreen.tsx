import React, { useCallback, useEffect, useState } from 'react';
import { Pressable, ScrollView, StyleSheet, Text, View } from 'react-native';
import { MobileApiError, mobileApi } from '../services/api';
import {
  BiometricEnrollmentStatus,
  formatMoney,
  PaymentRequestView,
  TransactionView,
  UserSummary,
  WalletSummary
} from '../types/payo';

interface WalletHomeScreenProps {
  token: string;
  user: UserSummary;
  onOpenApproval: (request: PaymentRequestView) => void;
  onOpenEnrollment: () => void;
  onOpenHistory: () => void;
  onLogout: () => void;
}

export function WalletHomeScreen({
  token,
  user,
  onOpenApproval,
  onOpenEnrollment,
  onOpenHistory,
  onLogout
}: WalletHomeScreenProps) {
  const [wallet, setWallet] = useState<WalletSummary | null>(null);
  const [pending, setPending] = useState<PaymentRequestView[]>([]);
  const [recentTxs, setRecentTxs] = useState<TransactionView[]>([]);
  const [bioStatus, setBioStatus] = useState<BiometricEnrollmentStatus | null>(null);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(async () => {
    setError(null);
    try {
      const [w, p, txs, bio] = await Promise.all([
        mobileApi.getWallet(token),
        mobileApi.getPendingRequests(token),
        mobileApi.getTransactions(token),
        mobileApi.getBiometricStatus(token).catch(() => ({
          enrolled: false,
          status: 'NOT_ENROLLED' as const
        }))
      ]);
      setWallet(w);
      setPending(p);
      setRecentTxs(txs.content.slice(0, 3));
      setBioStatus(bio);
    } catch (err) {
      setError(err instanceof MobileApiError ? err.message : 'Failed to refresh wallet');
    }
  }, [token]);

  useEffect(() => {
    void load();
  }, [load]);

  async function handleTopup() {
    setError(null);
    try {
      const updated = await mobileApi.sandboxTopup(token, 50_000);
      setWallet(updated);
    } catch (err) {
      setError(err instanceof MobileApiError ? err.message : 'Sandbox top-up failed');
    }
  }

  return (
    <ScrollView style={styles.screen} contentContainerStyle={styles.content}>
      <View style={styles.header}>
        <View>
          <Text style={styles.greeting}>Hi, {user.fullName}</Text>
          <Text style={styles.muted}>{user.publicId} · Sandbox Mode</Text>
        </View>
        <Pressable onPress={onLogout} style={styles.secondaryBtn}>
          <Text style={styles.secondaryBtnText}>Sign Out</Text>
        </Pressable>
      </View>

      {error ? <Text style={styles.error}>{error}</Text> : null}

      <View style={styles.walletCard}>
        <Text style={styles.muted}>Available Simulated Balance</Text>
        <Text style={styles.balance}>
          {formatMoney(wallet?.balanceMinor ?? 0, wallet?.currency ?? 'INR')}
        </Text>
        <View style={styles.row}>
          <Pressable onPress={() => void handleTopup()} style={styles.primaryBtn}>
            <Text style={styles.primaryBtnText}>+ Add INR 500 Test Funds</Text>
          </Pressable>
          <Pressable onPress={() => void load()} style={styles.secondaryBtn}>
            <Text style={styles.secondaryBtnText}>Refresh</Text>
          </Pressable>
        </View>
      </View>

      <View style={styles.card}>
        <Text style={styles.sectionTitle}>Optional Face Pay Enrollment</Text>
        <Text style={styles.muted}>
          Status: {bioStatus?.status ?? 'NOT_ENROLLED'} · Non-face PIN/app fallback always stays active.
        </Text>
        <Pressable onPress={onOpenEnrollment} style={styles.secondaryBtn}>
          <Text style={styles.secondaryBtnText}>Manage Consent &amp; Face Enrollment</Text>
        </Pressable>
      </View>

      <View style={styles.card}>
        <Text style={styles.sectionTitle}>Pending Payment Requests ({pending.length})</Text>
        {pending.length === 0 ? (
          <Text style={styles.muted}>No active requests awaiting approval.</Text>
        ) : (
          pending.map((pr) => (
            <Pressable
              key={pr.id}
              onPress={() => onOpenApproval(pr)}
              style={styles.itemRow}
            >
              <View>
                <Text style={styles.itemTitle}>{pr.merchantName}</Text>
                <Text style={styles.muted}>
                  {pr.publicId} · {pr.description}
                </Text>
              </View>
              <Text style={styles.amount}>{formatMoney(pr.amountMinor, pr.currency)}</Text>
            </Pressable>
          ))
        )}
      </View>

      <View style={styles.card}>
        <View style={styles.header}>
          <Text style={styles.sectionTitle}>Recent Transactions</Text>
          <Pressable onPress={onOpenHistory}>
            <Text style={styles.link}>View All</Text>
          </Pressable>
        </View>
        {recentTxs.length === 0 ? (
          <Text style={styles.muted}>No transactions yet.</Text>
        ) : (
          recentTxs.map((tx) => (
            <View key={tx.id} style={styles.itemRow}>
              <View>
                <Text style={styles.itemTitle}>{tx.merchantName}</Text>
                <Text style={styles.muted}>
                  {tx.referenceCode} · {tx.status}
                </Text>
              </View>
              <Text style={styles.amount}>{formatMoney(tx.amountMinor, tx.currency)}</Text>
            </View>
          ))
        )}
      </View>
    </ScrollView>
  );
}

const styles = StyleSheet.create({
  screen: { flex: 1, backgroundColor: '#f4f6f9' },
  content: { padding: 16, gap: 14 },
  header: { flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center' },
  greeting: { fontSize: 20, fontWeight: '800', color: '#102033' },
  muted: { color: '#5c6d80', fontSize: 13 },
  walletCard: {
    backgroundColor: '#f0fdfa',
    borderColor: '#99f6e4',
    borderWidth: 1,
    borderRadius: 12,
    padding: 16,
    gap: 10
  },
  balance: { fontSize: 28, fontWeight: '800', color: '#102033' },
  card: {
    backgroundColor: '#fff',
    borderColor: '#dde3ea',
    borderWidth: 1,
    borderRadius: 12,
    padding: 16,
    gap: 10
  },
  sectionTitle: { fontSize: 16, fontWeight: '700', color: '#102033' },
  row: { flexDirection: 'row', gap: 8, flexWrap: 'wrap' },
  itemRow: {
    flexDirection: 'row',
    justifyContent: 'space-between',
    alignItems: 'center',
    paddingVertical: 10,
    borderTopWidth: 1,
    borderTopColor: '#edf2f7'
  },
  itemTitle: { fontWeight: '700', color: '#102033' },
  amount: { fontWeight: '800', color: '#0b6e69' },
  primaryBtn: { backgroundColor: '#0b6e69', padding: 10, borderRadius: 8 },
  primaryBtnText: { color: '#fff', fontWeight: '700' },
  secondaryBtn: {
    backgroundColor: '#edf2f7',
    borderColor: '#dde3ea',
    borderWidth: 1,
    padding: 10,
    borderRadius: 8,
    alignItems: 'center'
  },
  secondaryBtnText: { color: '#102033', fontWeight: '600' },
  link: { color: '#0b6e69', fontWeight: '700' },
  error: { color: '#b91c1c', fontWeight: '600' }
});
