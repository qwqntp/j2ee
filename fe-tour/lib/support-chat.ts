import { ApiError, apiRequest } from "./api";
import type { SupportChatResponse } from "./types";

export function sendSupportMessage(message: string): Promise<SupportChatResponse> {
  return apiRequest<SupportChatResponse>("/api/support/chat", {
    method: "POST",
    body: { message },
    cache: "no-store",
  });
}

export function supportErrorMessage(error: unknown): string {
  if (error instanceof ApiError) {
    if (error.status === 401) {
      return "Please sign in to use support chat.";
    }
    if (error.status === 403) {
      return "Support chat is available for customer accounts only.";
    }
    if (error.status === 429) {
      return error.retryAfterSeconds !== null
        ? `Too many messages. Please wait ${error.retryAfterSeconds}s and try again.`
        : "Too many messages. Please try again later.";
    }
  }
  return "Support chat is unavailable right now. Please try again.";
}

export function messagesForAccount<T extends { accountId: number | null }>(
  messages: T[],
  accountId: number | null,
): T[] {
  return messages.filter((message) => message.accountId === accountId);
}

export function isSameAccount(
  currentAccountId: number | null,
  submittedAccountId: number | null,
): boolean {
  return currentAccountId === submittedAccountId;
}
