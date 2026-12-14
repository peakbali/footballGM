package com.peakbali.footballgm;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.android.billingclient.api.AcknowledgePurchaseParams;
import com.android.billingclient.api.BillingClient;
import com.android.billingclient.api.BillingClientStateListener;
import com.android.billingclient.api.BillingFlowParams;
import com.android.billingclient.api.BillingResult;
import com.android.billingclient.api.PendingPurchasesParams;
import com.android.billingclient.api.ProductDetails;
import com.android.billingclient.api.Purchase;
import com.android.billingclient.api.PurchasesUpdatedListener;
import com.android.billingclient.api.QueryProductDetailsParams;
import com.android.billingclient.api.QueryPurchasesParams;
import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Google Play Billing for the one-time "Full game" product (src/ui/billing.ts, docs/PLAY_STORE.md).
 *
 * JS API (all promises):
 *   connect()                 -> { ok, code }
 *   getProduct({ productId }) -> { found, price, title }
 *   listPurchases()           -> { purchases: [{ productId, purchaseToken, state, acknowledged }] }
 *   buy({ productId })        -> { status: purchased | pending | cancelled | owned | error, purchaseToken?, code? }
 * Purchases in the PURCHASED state are acknowledged here on the device (Play refunds them after 3 days otherwise).
 */
@CapacitorPlugin(name = "PlayBilling")
public class PlayBillingPlugin extends Plugin implements PurchasesUpdatedListener {

    private BillingClient client;
    private final List<PluginCall> waitingForConnection = new ArrayList<>();
    private final List<Runnable> pending = new ArrayList<>();
    private boolean connecting = false;
    /** the buy() call waiting for onPurchasesUpdated */
    @Nullable
    private PluginCall pendingBuy;

    @Override
    public void load() {
        client = BillingClient.newBuilder(getContext())
            .setListener(this)
            .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
            .enableAutoServiceReconnection()
            .build();
    }

    @Override
    protected void handleOnDestroy() {
        if (client != null) client.endConnection();
    }

    /** Runs `then` once the client is connected, or rejects the call. */
    private void whenReady(PluginCall call, Runnable then) {
        if (client.isReady()) {
            then.run();
            return;
        }
        synchronized (waitingForConnection) {
            waitingForConnection.add(call);
            pending.add(then);
            if (connecting) return;
            connecting = true;
        }
        client.startConnection(
            new BillingClientStateListener() {
                @Override
                public void onBillingSetupFinished(@NonNull BillingResult result) {
                    List<PluginCall> calls;
                    List<Runnable> runs;
                    synchronized (waitingForConnection) {
                        connecting = false;
                        calls = new ArrayList<>(waitingForConnection);
                        runs = new ArrayList<>(pending);
                        waitingForConnection.clear();
                        pending.clear();
                    }
                    boolean ok = result.getResponseCode() == BillingClient.BillingResponseCode.OK;
                    for (int i = 0; i < calls.size(); i++) {
                        if (ok) runs.get(i).run();
                        else calls.get(i).reject("Billing unavailable", String.valueOf(result.getResponseCode()));
                    }
                }

                @Override
                public void onBillingServiceDisconnected() {
                    // enableAutoServiceReconnection() reconnects on the next request
                }
            }
        );
    }

    @PluginMethod
    public void connect(PluginCall call) {
        whenReady(call, () -> {
            JSObject r = new JSObject();
            r.put("ok", true);
            call.resolve(r);
        });
    }

    private QueryProductDetailsParams productQuery(String productId) {
        return QueryProductDetailsParams.newBuilder()
            .setProductList(
                Collections.singletonList(
                    QueryProductDetailsParams.Product.newBuilder()
                        .setProductId(productId)
                        .setProductType(BillingClient.ProductType.INAPP)
                        .build()
                )
            )
            .build();
    }

    @PluginMethod
    public void getProduct(PluginCall call) {
        String productId = call.getString("productId");
        if (productId == null) {
            call.reject("productId missing");
            return;
        }
        whenReady(call, () ->
            client.queryProductDetailsAsync(productQuery(productId), (result, details) -> {
                JSObject r = new JSObject();
                List<ProductDetails> list = details.getProductDetailsList();
                if (result.getResponseCode() != BillingClient.BillingResponseCode.OK || list.isEmpty()) {
                    r.put("found", false);
                    r.put("code", result.getResponseCode());
                    call.resolve(r);
                    return;
                }
                ProductDetails d = list.get(0);
                r.put("found", true);
                r.put("title", d.getName());
                ProductDetails.OneTimePurchaseOfferDetails offer = d.getOneTimePurchaseOfferDetails();
                if (offer != null) r.put("price", offer.getFormattedPrice());
                call.resolve(r);
            })
        );
    }

    @PluginMethod
    public void listPurchases(PluginCall call) {
        whenReady(call, () ->
            client.queryPurchasesAsync(
                QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build(),
                (result, purchases) -> {
                    if (result.getResponseCode() != BillingClient.BillingResponseCode.OK) {
                        call.reject("Could not read purchases", String.valueOf(result.getResponseCode()));
                        return;
                    }
                    JSArray arr = new JSArray();
                    for (Purchase p : purchases) {
                        acknowledgeIfNeeded(p);
                        for (String id : p.getProducts()) arr.put(describe(p, id));
                    }
                    JSObject r = new JSObject();
                    r.put("purchases", arr);
                    call.resolve(r);
                }
            )
        );
    }

    @PluginMethod
    public void buy(PluginCall call) {
        String productId = call.getString("productId");
        if (productId == null) {
            call.reject("productId missing");
            return;
        }
        if (pendingBuy != null) {
            call.reject("A purchase is already in progress");
            return;
        }
        whenReady(call, () ->
            client.queryProductDetailsAsync(productQuery(productId), (result, details) -> {
                List<ProductDetails> list = details.getProductDetailsList();
                if (result.getResponseCode() != BillingClient.BillingResponseCode.OK || list.isEmpty()) {
                    finishBuy(call, "error", null, result.getResponseCode());
                    return;
                }
                BillingFlowParams params = BillingFlowParams.newBuilder()
                    .setProductDetailsParamsList(
                        Collections.singletonList(
                            BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(list.get(0)).build()
                        )
                    )
                    .build();
                getActivity().runOnUiThread(() -> {
                    pendingBuy = call;
                    BillingResult launch = client.launchBillingFlow(getActivity(), params);
                    if (launch.getResponseCode() != BillingClient.BillingResponseCode.OK) {
                        pendingBuy = null;
                        int code = launch.getResponseCode();
                        finishBuy(call, code == BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED ? "owned" : "error", null, code);
                    }
                });
            })
        );
    }

    @Override
    public void onPurchasesUpdated(@NonNull BillingResult result, @Nullable List<Purchase> purchases) {
        PluginCall call = pendingBuy;
        pendingBuy = null;
        int code = result.getResponseCode();
        Purchase bought = null;
        if (code == BillingClient.BillingResponseCode.OK && purchases != null) {
            for (Purchase p : purchases) {
                acknowledgeIfNeeded(p);
                if (bought == null) bought = p;
            }
        }
        // a purchase that completes later (pending payment) is picked up by listPurchases() on the next launch
        notifyListeners("purchasesUpdated", new JSObject());
        if (call == null) return;
        if (bought != null) {
            String status = bought.getPurchaseState() == Purchase.PurchaseState.PURCHASED ? "purchased" : "pending";
            finishBuy(call, status, bought.getPurchaseToken(), code);
        } else if (code == BillingClient.BillingResponseCode.USER_CANCELED) {
            finishBuy(call, "cancelled", null, code);
        } else if (code == BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED) {
            finishBuy(call, "owned", null, code);
        } else {
            finishBuy(call, "error", null, code);
        }
    }

    private void finishBuy(PluginCall call, String status, @Nullable String token, int code) {
        JSObject r = new JSObject();
        r.put("status", status);
        r.put("code", code);
        if (token != null) r.put("purchaseToken", token);
        call.resolve(r);
    }

    private JSObject describe(Purchase p, String productId) {
        JSObject o = new JSObject();
        o.put("productId", productId);
        o.put("purchaseToken", p.getPurchaseToken());
        o.put("state", p.getPurchaseState() == Purchase.PurchaseState.PURCHASED ? "purchased" : "pending");
        o.put("acknowledged", p.isAcknowledged());
        return o;
    }

    private void acknowledgeIfNeeded(Purchase p) {
        if (p.getPurchaseState() != Purchase.PurchaseState.PURCHASED || p.isAcknowledged()) return;
        client.acknowledgePurchase(
            AcknowledgePurchaseParams.newBuilder().setPurchaseToken(p.getPurchaseToken()).build(),
            (r) -> {
                // if this fails it is retried on the next launch (listPurchases), and the web worker is a backup
            }
        );
    }
}
