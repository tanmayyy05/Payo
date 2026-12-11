import React, { useState } from 'react';
import { Pressable, StyleSheet, Text, TextInput, View } from 'react-native';
import { MobileApiError, mobileApi } from '../services/api';
import { AuthResponse } from '../types/payo';

interface LoginScreenProps {
  onAuthenticated: (auth: AuthResponse) => Promise<void> | void;
}

export function LoginScreen({ onAuthenticated }: LoginScreenProps) {
  const [mode, setMode] = useState<'login' | 'register'>('login');
  const [fullName, setFullName] = useState('');
  const [email, setEmail] = useState('customer@payo.sandbox');
  const [password, setPassword] = useState('PayoDemo@123');
  const [pin, setPin] = useState('1234');
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function handleSubmit() {
    setError(null);
    setBusy(true);
    try {
      const auth =
        mode === 'login'
          ? await mobileApi.login(email.trim(), password)
          : await mobileApi.registerCustomer({
              fullName: fullName.trim(),
              email: email.trim(),
              password,
              pin: pin.trim()
            });
      await onAuthenticated(auth);
    } catch (err) {
      setError(err instanceof MobileApiError ? `${err.code}: ${err.message}` : 'Sign-in failed');
    } finally {
      setBusy(false);
    }
  }

  return (
    <View style={styles.container}>
      <Text style={styles.badge}>SANDBOX MVP · SIMULATED FUNDS ONLY</Text>
      <Text style={styles.title}>Payo Customer</Text>
      <Text style={styles.subtitle}>
        Review canonical payment requests, approve explicitly, and manage optional face consent.
      </Text>

      <View style={styles.tabRow}>
        <Pressable
          accessibilityRole="button"
          onPress={() => setMode('login')}
          style={[styles.tab, mode === 'login' && styles.tabActive]}
        >
          <Text style={[styles.tabText, mode === 'login' && styles.tabTextActive]}>Sign In</Text>
        </Pressable>
        <Pressable
          accessibilityRole="button"
          onPress={() => setMode('register')}
          style={[styles.tab, mode === 'register' && styles.tabActive]}
        >
          <Text style={[styles.tabText, mode === 'register' && styles.tabTextActive]}>Register</Text>
        </Pressable>
      </View>

      {mode === 'register' && (
        <>
          <TextInput
            style={styles.input}
            placeholder="Full Name"
            value={fullName}
            onChangeText={setFullName}
          />
          <TextInput
            style={styles.input}
            placeholder="Fallback PIN (4-6 digits)"
            value={pin}
            onChangeText={setPin}
            keyboardType="numeric"
            secureTextEntry
          />
        </>
      )}

      <TextInput
        style={styles.input}
        placeholder="Email"
        value={email}
        onChangeText={setEmail}
        autoCapitalize="none"
        keyboardType="email-address"
      />
      <TextInput
        style={styles.input}
        placeholder="Password"
        value={password}
        onChangeText={setPassword}
        secureTextEntry
      />

      {error ? <Text style={styles.error}>{error}</Text> : null}

      <Pressable
        accessibilityRole="button"
        disabled={busy}
        onPress={() => void handleSubmit()}
        style={styles.primaryBtn}
      >
        <Text style={styles.primaryBtnText}>
          {busy ? 'Working...' : mode === 'login' ? 'Sign In' : 'Create Sandbox Account'}
        </Text>
      </Pressable>
    </View>
  );
}

const styles = StyleSheet.create({
  container: { flex: 1, padding: 20, justifyContent: 'center', backgroundColor: '#f4f6f9' },
  badge: {
    alignSelf: 'flex-start',
    backgroundColor: '#fef3c7',
    color: '#92400e',
    fontWeight: '700',
    fontSize: 11,
    paddingHorizontal: 10,
    paddingVertical: 4,
    borderRadius: 999,
    marginBottom: 12
  },
  title: { fontSize: 28, fontWeight: '800', color: '#102033' },
  subtitle: { fontSize: 14, color: '#5c6d80', marginTop: 4, marginBottom: 18 },
  tabRow: { flexDirection: 'row', gap: 8, marginBottom: 14 },
  tab: {
    flex: 1,
    padding: 10,
    borderRadius: 8,
    borderWidth: 1,
    borderColor: '#dde3ea',
    backgroundColor: '#fff',
    alignItems: 'center'
  },
  tabActive: { backgroundColor: '#0b6e69', borderColor: '#0b6e69' },
  tabText: { fontWeight: '600', color: '#102033' },
  tabTextActive: { color: '#fff' },
  input: {
    backgroundColor: '#fff',
    borderWidth: 1,
    borderColor: '#dde3ea',
    borderRadius: 8,
    padding: 12,
    marginBottom: 10
  },
  error: { color: '#b91c1c', marginBottom: 10, fontWeight: '600' },
  primaryBtn: {
    backgroundColor: '#0b6e69',
    padding: 14,
    borderRadius: 8,
    alignItems: 'center',
    marginTop: 6
  },
  primaryBtnText: { color: '#fff', fontWeight: '700', fontSize: 15 }
});
