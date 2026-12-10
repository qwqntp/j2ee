import { ApiError, apiRequest } from "./api";
import { ensureSession } from "./auth";
import type { SupportChatResponse } from "./types";

function postSupportMessage(message: string): Promise<SupportChatResponse> {
  return apiRequest<SupportChatResponse>("/api/support/chat", {
    method: "POST",
    body: { message },
    cache: "no-store",
  });
}

export async function sendSupportMessage(
  message: string,
  accountId: number | null,
): Promise<SupportChatResponse> {
  try {
    return await postSupportMessage(message);
  } catch (error) {
    if (!(error instanceof ApiError) || error.status !== 401) throw error;
    // The 15-minute access cookie can expire while the widget stays open; the
    // refresh cookie still restores the session, so retry once before signing out.
    const session = await ensureSession();
    // Never replay the message under a different account.
    if (session === null || session.account.id !== accountId) throw error;
    return postSupportMessage(message);
  }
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
