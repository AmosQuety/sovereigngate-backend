/**
 * Not built yet. Delivers rows from the events table to merchants, signed with HMAC SHA-256, retrying after 5 min, 15 min, 1 h, 6 h
 * and 24 h. Merchants choose the URL, so refuse private and local addresses. Tables: webhook_endpoints,
 * webhook_deliveries.
 */
package com.sovereigngate.webhooks;
