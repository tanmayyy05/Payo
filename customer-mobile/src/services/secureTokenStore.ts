import * as Keychain from 'react-native-keychain';

export interface SecureTokenStore {
  getToken(): Promise<string | null>;
  setToken(token: string): Promise<void>;
  clearToken(): Promise<void>;
}

const SERVICE_NAME = 'com.payo.mobile.auth';

/**
 * Stores JWT access tokens in platform Keychain / Keystore via react-native-keychain.
 * Never persists auth tokens in plaintext AsyncStorage.
 */
export const keychainTokenStore: SecureTokenStore = {
  async getToken(): Promise<string | null> {
    const creds = await Keychain.getGenericPassword({ service: SERVICE_NAME });
    return creds ? creds.password : null;
  },
  async setToken(token: string): Promise<void> {
    await Keychain.setGenericPassword('payo_session', token, {
      service: SERVICE_NAME,
      accessible: Keychain.ACCESSIBLE.WHEN_UNLOCKED_THIS_DEVICE_ONLY
    });
  },
  async clearToken(): Promise<void> {
    await Keychain.resetGenericPassword({ service: SERVICE_NAME });
  }
};
