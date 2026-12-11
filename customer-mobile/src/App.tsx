import React, { useEffect, useState } from 'react';
import { SafeAreaView, StyleSheet, Text, View } from 'react-native';
import { FaceEnrollmentScreen } from './screens/FaceEnrollmentScreen';
import { LoginScreen } from './screens/LoginScreen';
import { PaymentApprovalScreen } from './screens/PaymentApprovalScreen';
import { TransactionHistoryScreen } from './screens/TransactionHistoryScreen';
import { WalletHomeScreen } from './screens/WalletHomeScreen';
import { mobileApi } from './services/api';
import { keychainTokenStore } from './services/secureTokenStore';
import { AuthResponse, PaymentRequestView, UserSummary } from './types/payo';

type Route =
  | { name: 'wallet' }
  | { name: 'enrollment' }
  | { name: 'history' }
  | { name: 'approval'; request: PaymentRequestView };

export default function App() {
  const [token, setToken] = useState<string | null>(null);
  const [user, setUser] = useState<UserSummary | null>(null);
  const [route, setRoute] = useState<Route>({ name: 'wallet' });
  const [banner, setBanner] = useState<string | null>(null);
  const [booting, setBooting] = useState(true);

  useEffect(() => {
    keychainTokenStore
      .getToken()
      .then(async (stored) => {
        if (stored) {
          const me = await mobileApi.me(stored);
          setToken(stored);
          setUser(me);
        }
      })
      .catch(async () => {
        await keychainTokenStore.clearToken();
      })
      .finally(() => setBooting(false));
  }, []);

  async function handleAuthenticated(auth: AuthResponse) {
    await keychainTokenStore.setToken(auth.accessToken);
    setToken(auth.accessToken);
    setUser(auth.user);
    setRoute({ name: 'wallet' });
  }

  async function handleLogout() {
    await keychainTokenStore.clearToken();
    setToken(null);
    setUser(null);
  }

  if (booting) {
    return (
      <SafeAreaView style={styles.center}>
        <Text>Loading Payo Customer...</Text>
      </SafeAreaView>
    );
  }

  if (!token || !user) {
    return (
      <SafeAreaView style={styles.flex}>
        <LoginScreen onAuthenticated={handleAuthenticated} />
      </SafeAreaView>
    );
  }

  return (
    <SafeAreaView style={styles.flex}>
      {banner ? (
        <View style={styles.banner}>
          <Text style={styles.bannerText}>{banner}</Text>
        </View>
      ) : null}

      {route.name === 'wallet' && (
        <WalletHomeScreen
          token={token}
          user={user}
          onOpenApproval={(req) => {
            setBanner(null);
            setRoute({ name: 'approval', request: req });
          }}
          onOpenEnrollment={() => {
            setBanner(null);
            setRoute({ name: 'enrollment' });
          }}
          onOpenHistory={() => {
            setBanner(null);
            setRoute({ name: 'history' });
          }}
          onLogout={() => void handleLogout()}
        />
      )}

      {route.name === 'enrollment' && (
        <FaceEnrollmentScreen token={token} onBack={() => setRoute({ name: 'wallet' })} />
      )}

      {route.name === 'history' && (
        <TransactionHistoryScreen token={token} onBack={() => setRoute({ name: 'wallet' })} />
      )}

      {route.name === 'approval' && (
        <PaymentApprovalScreen
          token={token}
          request={route.request}
          onCompleted={(msg) => {
            setBanner(msg);
            setRoute({ name: 'wallet' });
          }}
          onBack={() => setRoute({ name: 'wallet' })}
        />
      )}
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  flex: { flex: 1, backgroundColor: '#f4f6f9' },
  center: { flex: 1, alignItems: 'center', justifyContent: 'center' },
  banner: { backgroundColor: '#dcfce7', padding: 10 },
  bannerText: { color: '#15803d', fontWeight: '700', textAlign: 'center' }
});
