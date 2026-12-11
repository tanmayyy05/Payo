import React, { useEffect, useState } from 'react';
import { Pressable, ScrollView, StyleSheet, Text, View } from 'react-native';
import { mobileApi } from '../services/api';
import { formatMoney, TransactionView } from '../types/payo';

interface TransactionHistoryScreenProps {
  token: string;
  onBack: () => void;
}

export function TransactionHistoryScreen({ token, onBack }: TransactionHistoryScreenProps) {
  const [items, setItems] = useState<TransactionView[]>([]);

  useEffect(() => {
    void mobileApi.getTransactions(token).then((res) => setItems(res.content));
  }, [token]);

  return (
    <ScrollView style={styles.screen} contentContainerStyle={styles.content}>
      <View style={styles.header}>
        <Text style={styles.title}>Transaction History</Text>
        <Pressable onPress={onBack} style={styles.backBtn}>
          <Text style={styles.backText}>Back</Text>
        </Pressable>
      </View>
      {items.map((tx) => (
        <View key={tx.id} style={styles.card}>
          <Text style={styles.merchant}>{tx.merchantName}</Text>
          <Text style={styles.amount}>{formatMoney(tx.amountMinor, tx.currency)}</Text>
          <Text style={styles.meta}>
            Ref: {tx.referenceCode} · Status: {tx.status}
          </Text>
          <Text style={styles.meta}>{new Date(tx.createdAt).toLocaleString()}</Text>
        </View>
      ))}
    </ScrollView>
  );
}

const styles = StyleSheet.create({
  screen: { flex: 1, backgroundColor: '#f4f6f9' },
  content: { padding: 16, gap: 10 },
  header: { flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center' },
  title: { fontSize: 20, fontWeight: '800', color: '#102033' },
  card: {
    backgroundColor: '#fff',
    borderRadius: 10,
    borderWidth: 1,
    borderColor: '#dde3ea',
    padding: 14,
    gap: 4
  },
  merchant: { fontWeight: '700', fontSize: 16, color: '#102033' },
  amount: { fontWeight: '800', color: '#0b6e69' },
  meta: { fontSize: 12, color: '#5c6d80' },
  backBtn: { padding: 8, backgroundColor: '#edf2f7', borderRadius: 8 },
  backText: { fontWeight: '600', color: '#102033' }
});
