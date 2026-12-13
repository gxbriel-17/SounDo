export const PRO_PRODUCT_ID = "soundo_pro_lifetime";
export const PRO_PRICE_VALUE = "99.00";
export const PRO_CURRENCY = "RUB";

export interface YooPaymentForEntitlement {
  id: string;
  status: string;
  paid: boolean;
  test: boolean;
  amount: { value: string; currency: string };
  metadata?: Record<string, string>;
}

/** Fail-closed gate used before any signed lifetime license is issued. */
export function qualifiesForPro(
  payment: YooPaymentForEntitlement,
  expectedOrderId: string,
  expectedTest: boolean,
): boolean {
  return payment.status === "succeeded" &&
    payment.paid === true &&
    payment.amount?.value === PRO_PRICE_VALUE &&
    payment.amount?.currency === PRO_CURRENCY &&
    payment.test === expectedTest &&
    payment.metadata?.order_id === expectedOrderId &&
    payment.metadata?.product_id === PRO_PRODUCT_ID;
}

export function hasFullSuccessfulRefund(
  refunds: Array<{ status?: string; payment_id?: string; amount?: { value?: string; currency?: string } }>,
  paymentId: string,
  paymentAmount: { value: string; currency: string },
): boolean {
  const refundedMinorUnits = refunds
    .filter(refund => refund.payment_id === paymentId && refund.status === "succeeded" && refund.amount?.currency === paymentAmount.currency)
    .reduce((sum, refund) => sum + toMinorUnits(refund.amount?.value), 0n);
  return refundedMinorUnits >= toMinorUnits(paymentAmount.value);
}

function toMinorUnits(value?: string): bigint {
  if (!value || !/^\d+(?:\.\d{1,2})?$/.test(value)) return 0n;
  const [whole, fraction = ""] = value.split(".");
  return BigInt(whole) * 100n + BigInt(fraction.padEnd(2, "0"));
}
