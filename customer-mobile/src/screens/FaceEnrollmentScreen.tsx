import React, { useCallback, useEffect, useState } from 'react';
import { Pressable, StyleSheet, Switch, Text, View } from 'react-native';
import { MobileApiError, mobileApi } from '../services/api';
import { BiometricEnrollmentStatus } from '../types/payo';

const CONSENT_VERSION = 'v1.0-sandbox';

interface FaceEnrollmentScreenProps {
  token: string;
  onBack: () => void;
}

export function FaceEnrollmentScreen({ token, onBack }: FaceEnrollmentScreenProps) {
  const [status, setStatus] = useState<BiometricEnrollmentStatus | null>(null);
  const [consentAccepted, setConsentAccepted] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [info, setInfo] = useState<string | null>(null);

  const load = useCallback(async () => {
    try {
      setStatus(await mobileApi.getBiometricStatus(token));
    } catch {
      setStatus({ enrolled: false, status: 'NOT_ENROLLED' });
    }
  }, [token]);

  useEffect(() => {
    void load();
  }, [load]);

  async function handleEnroll() {
    setError(null);
    setInfo(null);
    if (!consentAccepted) {
      setError('You must explicitly accept the biometric notice and consent before enrolling.');
      return;
    }
    try {
      const updated = await mobileApi.enrollBiometric(token, {
        consentAccepted: true,
        consentVersion: CONSENT_VERSION
      });
      setStatus(updated);
      setInfo('Sandbox face enrollment recorded (protected reference only; no raw video stored).');
    } catch (err) {
      setError(err instanceof MobileApiError ? err.message : 'Enrollment failed');
    }
  }

  async function handleRevoke() {
    setError(null);
    setInfo(null);
    try {
      const updated = await mobileApi.revokeBiometric(token);
      setStatus(updated);
      setConsentAccepted(false);
      setInfo('Consent revoked and biometric template deleted.');
    } catch (err) {
      setError(err instanceof MobileApiError ? err.message : 'Revocation failed');
    }
  }

  return (
    <View style={styles.container}>
      <View style={styles.card}>
        <Text style={styles.title}>Face Payment Consent ({CONSENT_VERSION})</Text>
        <Text style={styles.body}>
          - Purpose: Optional identity signal at participating Payo kiosks.{'\n'}
          - Data Minimization: No raw camera video or face images are retained by default.{'\n'}
          - Authorization Boundary: A face match never debits your wallet without explicit approval.{'\n'}
          - Fallback &amp; Deletion: PIN/app approval remains available anytime; revoking deletes your template.
        </Text>

        <Text style={styles.status}>Current Status: {status?.status ?? 'NOT_ENROLLED'}</Text>

        <View style={styles.switchRow}>
          <Text style={styles.switchLabel}>I give explicit opt-in consent</Text>
          <Switch value={consentAccepted} onValueChange={setConsentAccepted} />
        </View>

        {error ? <Text style={styles.error}>{error}</Text> : null}
        {info ? <Text style={styles.info}>{info}</Text> : null}

        <Pressable
          accessibilityRole="button"
          onPress={() => void handleEnroll()}
          style={styles.primaryBtn}
        >
          <Text style={styles.primaryBtnText}>Consent &amp; Enroll Face</Text>
        </Pressable>

        {status?.enrolled ? (
          <Pressable
            accessibilityRole="button"
            onPress={() => void handleRevoke()}
            style={styles.dangerBtn}
          >
            <Text style={styles.dangerBtnText}>Revoke Consent &amp; Delete Template</Text>
          </Pressable>
        ) : null}

        <Pressable onPress={onBack} style={styles.backBtn}>
          <Text style={styles.backText}>Back</Text>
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
    gap: 12
  },
  title: { fontSize: 20, fontWeight: '800', color: '#102033' },
  body: { fontSize: 13, color: '#475569', lineHeight: 20 },
  status: { fontWeight: '700', color: '#0b6e69' },
  switchRow: { flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center' },
  switchLabel: { fontWeight: '600', color: '#102033' },
  error: { color: '#b91c1c', fontWeight: '600' },
  info: { color: '#15803d', fontWeight: '600' },
  primaryBtn: { backgroundColor: '#0b6e69', padding: 13, borderRadius: 8, alignItems: 'center' },
  primaryBtnText: { color: '#fff', fontWeight: '700' },
  dangerBtn: { backgroundColor: '#fee2e2', padding: 12, borderRadius: 8, alignItems: 'center' },
  dangerBtnText: { color: '#b91c1c', fontWeight: '700' },
  backBtn: { alignItems: 'center', paddingTop: 4 },
  backText: { color: '#5c6d80', fontWeight: '600' }
});
