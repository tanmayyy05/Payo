package com.payo.providers;

import com.payo.config.ApiException;
import com.payo.config.PayoProperties;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Component
public class ProviderRegistry {

    public static final String DEFAULT_PROVIDER = "SIMULATED_SANDBOX_WALLET";

    private final Map<String, PaymentProviderAdapter> adapters;
    private final PayoProperties properties;

    public ProviderRegistry(List<PaymentProviderAdapter> adapterList, PayoProperties properties) {
        this.adapters = adapterList.stream()
                .collect(Collectors.toMap(PaymentProviderAdapter::providerCode, Function.identity()));
        this.properties = properties;
    }

    public PaymentProviderAdapter resolve(String providerCode) {
        String code = (providerCode == null || providerCode.isBlank()) ? DEFAULT_PROVIDER : providerCode.trim();
        PaymentProviderAdapter adapter = adapters.get(code);
        if (adapter == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "UNSUPPORTED_PROVIDER", "Unknown payment provider: " + code);
        }
        if (adapter.isLive() && !properties.isLiveModeEnabled()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "LIVE_MODE_DISABLED", "Live payment adapters are disabled");
        }
        return adapter;
    }

    public List<String> listAvailableCodes() {
        return adapters.keySet().stream().sorted().toList();
    }
}
