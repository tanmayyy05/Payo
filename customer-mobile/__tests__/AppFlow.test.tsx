import React from 'react';
import { fireEvent, render, waitFor } from '@testing-library/react-native';
import { FaceEnrollmentScreen } from '../src/screens/FaceEnrollmentScreen';
import { PaymentApprovalScreen } from '../src/screens/PaymentApprovalScreen';
import { mobileApi } from '../src/services/api';
import { formatMoney } from '../src/types/payo';

jest.mock('react-native-keychain', () => ({
  ACCESSIBLE: { WHEN_UNLOCKED_THIS_DEVICE_ONLY: 'WHEN_UNLOCKED_THIS_DEVICE_ONLY' },
  getGenericPassword: jest.fn(async () => false),
  setGenericPassword: jest.fn(async () => true),
  resetGenericPassword: jest.fn(async () => true)
}));

describe('Payo Customer Mobile Phase 2 Tests', () => {
  it('formats integer paise without floating point drift', () => {
    expect(formatMoney(18000, 'INR')).toBe('INR 180.00');
  });

  it('requires explicit consent toggle before face enrollment can proceed', async () => {
    jest.spyOn(mobileApi, 'getBiometricStatus').mockResolvedValueOnce({
      enrolled: false,
      status: 'NOT_ENROLLED'
    });
    const enrollSpy = jest.spyOn(mobileApi, 'enrollBiometric');

    const { getByText } = render(
      <FaceEnrollmentScreen token="tok" onBack={() => {}} />
    );

    fireEvent.press(getByText('Consent & Enroll Face'));
    await waitFor(() => {
      expect(getByText(/explicitly accept/i)).toBeTruthy();
    });
    expect(enrollSpy).not.toHaveBeenCalled();
  });

  it('displays canonical merchant and amount and requires explicit approve/decline', async () => {
    const approveSpy = jest.spyOn(mobileApi, 'approveRequest').mockResolvedValueOnce({
      id: 'tx-1',
      referenceCode: 'PAY-1234',
      paymentRequestId: 'pr-1',
      merchantName: 'Cafe Demo',
      amountMinor: 18000,
      refundedMinor: 0,
      currency: 'INR',
      status: 'SUCCEEDED',
      createdAt: new Date().toISOString()
    });
    const onCompleted = jest.fn();

    const { getByPlaceholderText, getByText } = render(
      <PaymentApprovalScreen
        token="tok"
        request={{
          id: 'pr-1',
          publicId: 'PR-DEMO1',
          merchantId: 'mer-1',
          merchantName: 'Cafe Demo',
          amountMinor: 18000,
          currency: 'INR',
          description: 'Filter Coffee',
          status: 'AWAITING_APPROVAL',
          verificationMode: 'FACE_ASSISTED',
          expiresAt: new Date(Date.now() + 120000).toISOString(),
          createdAt: new Date().toISOString()
        }}
        onCompleted={onCompleted}
        onBack={() => {}}
      />
    );

    expect(getByText('Cafe Demo')).toBeTruthy();
    expect(getByText('INR 180.00')).toBeTruthy();

    fireEvent.changeText(getByPlaceholderText('Enter 4-6 digit PIN'), '1234');
    fireEvent.press(getByText('Approve Payment'));

    await waitFor(() => expect(approveSpy).toHaveBeenCalledTimes(1));
    expect(onCompleted).toHaveBeenCalledWith(expect.stringContaining('PAY-1234'));
  });
});
