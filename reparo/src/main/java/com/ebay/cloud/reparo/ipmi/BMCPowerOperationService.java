package com.ebay.cloud.reparo.ipmi;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService.BMCOperation;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.util.LOG;

/**
 * Centralizes BMC power operation calls while preserving the existing fallback order.
 */
public class BMCPowerOperationService {

    private BMCPowerOperationService() {
    }

    private static class ClassHolder {
        private static final BMCPowerOperationService s_instance = new BMCPowerOperationService();
    }

    public static BMCPowerOperationService getInstance() {
        return ClassHolder.s_instance;
    }

    public enum PowerOperationMethod {
        LOCAL_IPMI_COMMAND,
        BMC_SPC_INTEGRATION,
        NONE
    }

    public static class PowerOperationResult {
        private final boolean success;
        private final BMCOperation operation;
        private final PowerOperationMethod method;
        private final boolean powerStateVerified;
        private final boolean powerCommandAccepted;
        private final String powerStatus;

        private PowerOperationResult(boolean success, BMCOperation operation, PowerOperationMethod method,
                boolean powerStateVerified, boolean powerCommandAccepted, String powerStatus) {
            this.success = success;
            this.operation = operation;
            this.method = method;
            this.powerStateVerified = powerStateVerified;
            this.powerCommandAccepted = powerCommandAccepted;
            this.powerStatus = powerStatus;
        }

        public boolean isSuccess() {
            return success;
        }

        public BMCOperation getOperation() {
            return operation;
        }

        public PowerOperationMethod getMethod() {
            return method;
        }

        public boolean isPowerStateVerified() {
            return powerStateVerified;
        }

        public boolean isPowerCommandAccepted() {
            return powerCommandAccepted;
        }

        public String getPowerStatus() {
            return powerStatus;
        }

        private static PowerOperationResult success(BMCOperation operation, PowerOperationMethod method,
                boolean powerStateVerified, boolean powerCommandAccepted) {
            return new PowerOperationResult(true, operation, method, powerStateVerified, powerCommandAccepted, null);
        }

        private static PowerOperationResult failure(BMCOperation operation) {
            return new PowerOperationResult(false, operation, PowerOperationMethod.NONE, false, false, null);
        }

        private static PowerOperationResult statusResult(BMCOperation operation, PowerOperationMethod method, String powerStatus) {
            return new PowerOperationResult(true, operation, method, false, false, powerStatus);
        }
    }

    public PowerOperationResult performPowerOperation(final String assetId, final BMCOperation operation,
            final int localIpmiTimeout, final int localIpmiRetry) throws Exception {
        BMC bmc = buildBMC(assetId);
        return performPowerOperation(bmc, operation, localIpmiTimeout, localIpmiRetry);
    }

    public PowerOperationResult performPowerOperation(final BMC bmc, final BMCOperation operation,
            final int localIpmiTimeout, final int localIpmiRetry) throws Exception {
        if (BMCOperation.BMCPOWERON.equals(operation)) {
            return powerOn(bmc, localIpmiTimeout, localIpmiRetry);
        }
        if (BMCOperation.BMCPOWEROFF.equals(operation)) {
            return powerOff(bmc, localIpmiTimeout, localIpmiRetry, false);
        }
        if (BMCOperation.BMCREBOOT.equals(operation)) {
            return powerOff(bmc, localIpmiTimeout, localIpmiRetry, true);
        }
        if (BMCOperation.BMCSTATUS.equals(operation)) {
            return powerStatus(bmc, localIpmiTimeout, localIpmiRetry);
        }
        throw new UnsupportedOperationException("Unsupported BMC power operation: " + operation);
    }

    public PowerOperationResult powerStatus(final BMC bmc, final int localIpmiTimeout, final int localIpmiRetry) throws Exception {
        try {
            String response = bmc.exeCommonIPMICommand("power status", localIpmiTimeout, localIpmiRetry);
            if (StringUtils.isNotBlank(response)) {
                if (response.toLowerCase().contains("power is on")) {
                    return PowerOperationResult.statusResult(BMCOperation.BMCSTATUS, PowerOperationMethod.LOCAL_IPMI_COMMAND, "on");
                }
                if (response.toLowerCase().contains("power is off")) {
                    return PowerOperationResult.statusResult(BMCOperation.BMCSTATUS, PowerOperationMethod.LOCAL_IPMI_COMMAND, "off");
                }
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Common IPMI command failed for power status");
        }

        if (PaasContext.getBooleanProperty("bmc.enable", true)) {
            String spcStatus = BMCSPCIntegrationService.getInstance().spcPowerAPI(bmc, BMCOperation.BMCSTATUS);
            return PowerOperationResult.statusResult(BMCOperation.BMCSTATUS, PowerOperationMethod.BMC_SPC_INTEGRATION, spcStatus);
        }
        return PowerOperationResult.statusResult(BMCOperation.BMCSTATUS, PowerOperationMethod.NONE, "unknown");
    }

    public PowerOperationResult powerOn(final BMC bmc, final int localIpmiTimeout,
            final int localIpmiRetry) throws Exception {
        PowerOperationResult result = powerByCommonIPMICommand(bmc, BMCOperation.BMCPOWERON, "power on",
                "power is on", localIpmiTimeout, localIpmiRetry);
        if (result.isSuccess()) {
            return result;
        }

        return powerByBMCSPCIntegration(bmc, BMCOperation.BMCPOWERON);
    }

    public PowerOperationResult powerOff(final BMC bmc, final int localIpmiTimeout,
            final int localIpmiRetry, final boolean graceful) throws Exception {
        BMCOperation operation = graceful ? BMCOperation.BMCREBOOT : BMCOperation.BMCPOWEROFF;
        String powerCommand = graceful ? "power soft" : "power off";

        PowerOperationResult result = powerByCommonIPMICommand(bmc, operation, powerCommand,
                "power is off", localIpmiTimeout, localIpmiRetry);
        if (result.isSuccess()) {
            LOG.INFO(this, String.format("BMC power off successfully by common IPMI command: %s", powerCommand));
            return result;
        }
        LOG.INFO(this, String.format("Failed to power off by common IPMI command: %s, will try BMC SPC integration. Error details: operation=%s, method=%s, powerStateVerified=%s, powerCommandAccepted=%s",
                powerCommand, result.getOperation(), result.getMethod(), result.isPowerStateVerified(), result.isPowerCommandAccepted()));

        return powerByBMCSPCIntegration(bmc, operation);
    }

    private BMC buildBMC(final String assetId) throws Exception {
        if (StringUtils.isBlank(assetId)) {
            throw new IllegalArgumentException("assetId is required to perform BMC power operation");
        }

        String rackId = StateServer.getInstance().getRack(assetId, StateServer.SOURCE.DEFAULT);
        EntityResult result = StateServer.getInstance().asset(rackId, assetId, StateServer.SOURCE.DEFAULT);
        Entity asset = result == null ? null : result.getSingle();
        if (asset == null && StringUtils.isBlank(rackId)) {
            result = StateServer.getInstance().asset(null, assetId, StateServer.SOURCE.DEFAULT);
            asset = result == null ? null : result.getSingle();
        }
        if (asset == null) {
            throw new IllegalArgumentException("Cannot find asset metadata for assetId: " + assetId);
        }
        if (StringUtils.isBlank(rackId)) {
            rackId = asset.get(StateConstants.RACKID);
        }

        return new BMC(rackId, assetId, asset.get(StateConstants.MANUFACTURER), asset.get(StateConstants.MAC),
                asset.get(StateConstants.ETHMAC), asset.get(StateConstants.LOMIP),
                asset.get(StateConstants.BMC_IPADDRESS), asset.get(StateConstants.LOMFQDN));
    }

    private PowerOperationResult powerByCommonIPMICommand(final BMC bmc, final BMCOperation operation,
            final String powerCommand, final String expectedPowerStatus,
            final int localIpmiTimeout, final int localIpmiRetry) {
        try {
            LOG.INFO(this, String.format("BMC power operation start: %s", powerCommand));
            bmc.exeCommonIPMICommand(powerCommand, localIpmiTimeout, localIpmiRetry);
            LOG.INFO(this, String.format("BMC power operation executed: %s", powerCommand));

            String response = null;
            for (int i = 0; i < 10; i++) {
                response = bmc.exeCommonIPMICommand("power status", 10, 1);
                LOG.INFO(this, String.format("BMC power status queried during %s", powerCommand));
                if (StringUtils.isNotBlank(response)
                        && response.toLowerCase().contains(expectedPowerStatus.toLowerCase())) {
                    break;
                }
                Thread.sleep(6000);
            }

            if (StringUtils.isNotBlank(response)
                    && response.toLowerCase().contains(expectedPowerStatus.toLowerCase())) {
                return PowerOperationResult.success(operation,
                        PowerOperationMethod.LOCAL_IPMI_COMMAND, true, true);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, String.format("Common IPMI command failed for operation %s", operation));
        }
        return PowerOperationResult.failure(operation);
    }

    private PowerOperationResult powerByBMCSPCIntegration(final BMC bmc, final BMCOperation operation) throws Exception {
        if (!PaasContext.getBooleanProperty("bmc.enable", true)) {
            return PowerOperationResult.failure(operation);
        }

        String expectedStatus = BMCOperation.BMCPOWERON.equals(operation) ? "on" : "off";
        String actionName = BMCOperation.BMCPOWERON.equals(operation) ? "Powered on" : "Powered off";

        int retry = PaasContext.getIntProperty("bmc.retry", 3);
        while (retry > 0) {
            retry--;
            boolean isPowerOpSuccess = Boolean.parseBoolean(BMCSPCIntegrationService.getInstance()
                    .spcPowerAPI(bmc, operation));
            Thread.sleep(10000);
            String powerStatus = BMCSPCIntegrationService.getInstance().spcPowerAPI(bmc, BMCOperation.BMCSTATUS);
            LOG.DEBUG(this, String.format("Verify power status: %s", powerStatus));
            if (StringUtils.equalsIgnoreCase(powerStatus, expectedStatus)) {
                return PowerOperationResult.success(operation,
                        PowerOperationMethod.BMC_SPC_INTEGRATION, true, isPowerOpSuccess);
            } else {
                LOG.DEBUG(this, String.format("%s the server failed, retry for %d...", actionName,
                        PaasContext.getIntProperty("bmc.retry", 3) - retry));
                Thread.sleep(5000);
            }
        }
        return PowerOperationResult.failure(operation);
    }
}
