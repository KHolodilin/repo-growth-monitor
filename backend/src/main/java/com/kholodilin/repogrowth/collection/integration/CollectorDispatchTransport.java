package com.kholodilin.repogrowth.collection.integration;

import com.kholodilin.repogrowth.collection.model.DispatchClaim;
import com.kholodilin.repogrowth.collection.model.DispatchSendResult;

/** Outbound transport for collector job dispatch. */
public interface CollectorDispatchTransport {
  DispatchSendResult send(DispatchClaim claim);
}
