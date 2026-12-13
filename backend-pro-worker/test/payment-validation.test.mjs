import assert from 'node:assert/strict';
import test from 'node:test';
import { hasFullSuccessfulRefund, qualifiesForPro } from '../src/payment-validation.ts';

const valid = () => ({
  id: 'payment-1',
  status: 'succeeded',
  paid: true,
  test: true,
  amount: { value: '99.00', currency: 'RUB' },
  metadata: { order_id: 'order-1', product_id: 'soundo_pro_lifetime' },
});

test('grants only a paid 99 RUB sandbox payment for the matching order and SKU', () => {
  assert.equal(qualifiesForPro(valid(), 'order-1', true), true);
});

test('rejects pending and waiting-for-capture states', () => {
  for (const status of ['pending', 'waiting_for_capture']) {
    assert.equal(qualifiesForPro({ ...valid(), status }, 'order-1', true), false);
  }
});

test('rejects a payment that is not marked paid', () => {
  assert.equal(qualifiesForPro({ ...valid(), paid: false }, 'order-1', true), false);
});

test('rejects wrong price, currency, order, SKU, or test/live environment', () => {
  const cases = [
    { ...valid(), amount: { value: '1.00', currency: 'RUB' } },
    { ...valid(), amount: { value: '99.00', currency: 'USD' } },
    { ...valid(), metadata: { order_id: 'other-order', product_id: 'soundo_pro_lifetime' } },
    { ...valid(), metadata: { order_id: 'order-1', product_id: 'other-product' } },
    { ...valid(), test: false },
  ];
  for (const payment of cases) assert.equal(qualifiesForPro(payment, 'order-1', true), false);
});

test('revokes only after successful refunds for the same payment total 99 RUB', () => {
  const refunds = [
    { status: 'canceled', payment_id: 'payment-1', amount: { value: '99.00', currency: 'RUB' } },
    { status: 'succeeded', payment_id: 'another-payment', amount: { value: '99.00', currency: 'RUB' } },
    { status: 'succeeded', payment_id: 'payment-1', amount: { value: '20.00', currency: 'RUB' } },
  ];
  assert.equal(hasFullSuccessfulRefund(refunds, 'payment-1', { value: '99.00', currency: 'RUB' }), false);
  assert.equal(hasFullSuccessfulRefund([
    ...refunds,
    { status: 'succeeded', payment_id: 'payment-1', amount: { value: '79.00', currency: 'RUB' } },
  ], 'payment-1', { value: '99.00', currency: 'RUB' }), true);
  assert.equal(hasFullSuccessfulRefund(refunds, 'missing', { value: '99.00', currency: 'RUB' }), false);
  assert.equal(hasFullSuccessfulRefund([
    { status: 'succeeded', payment_id: 'payment-1', amount: { value: '99.00', currency: 'USD' } },
  ], 'payment-1', { value: '99.00', currency: 'RUB' }), false);
});

test('does not round huge refund amounts into a full refund', () => {
  assert.equal(hasFullSuccessfulRefund([
    { status: 'succeeded', payment_id: 'payment-1', amount: { value: '9007199254740991.00', currency: 'RUB' } },
  ], 'payment-1', { value: '99.00', currency: 'RUB' }), true);
  assert.equal(hasFullSuccessfulRefund([
    { status: 'succeeded', payment_id: 'payment-1', amount: { value: '98.999999999999999999', currency: 'RUB' } },
  ], 'payment-1', { value: '99.00', currency: 'RUB' }), false);
});
