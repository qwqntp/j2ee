import { parsePhoneNumberFromString } from "libphonenumber-js/max";

export const PHONE_ERROR = "Enter a valid phone number (include + and country code for international numbers).";

export function isValidOptionalPhone(value: string | null | undefined): boolean {
  const phone = value?.trim() ?? "";
  if (!phone) return true;
  if (phone.length > 20 || !/^\+?[\d\s().-]+$/.test(phone)) return false;
  const parsed = parsePhoneNumberFromString(phone, { defaultCountry: "VN", extract: false });
  return parsed?.isValid() ?? false;
}
