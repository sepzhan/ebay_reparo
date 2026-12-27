package com.ebay.cloud.reparo.iaas;

import org.apache.commons.lang.StringUtils;
import com.ebay.cloud.reparo.diagnostics.FaultReport;

public class IaasFaults {

    public final static FaultMap[] faultMap = new FaultMap[] {
            // OSP Exceptions
            // https://wiki.vip.corp.ebay.com/pages/viewpage.action?pageId=165082804
            new FaultMap(101, FaultReport.FAULT.IAAS, "Failure in connection level operations."),
            new FaultMap(111, FaultReport.FAULT.IAAS, "Failure in retriable operations."),
            new FaultMap(200, FaultReport.FAULT.IAAS, "Failed in preboot (timeout): Please check boot order."),
            new FaultMap(201, FaultReport.FAULT.IAAS, "Failed in postboot (timeout): Please check boot order."),
            new FaultMap(202, FaultReport.FAULT.IAAS, "Failure while making changes to the bootserver, retriable."),
            new FaultMap(211, FaultReport.FAULT.IAAS, "Generic operation failure exception."),
            new FaultMap(220, FaultReport.FAULT.IAAS, "Failure with lock service."),
            new FaultMap(261, FaultReport.FAULT.IAAS, "Failure in system level operations, retriable."),
            new FaultMap(351, FaultReport.FAULT.IAAS, "Exception during database operations."),
            new FaultMap(352, FaultReport.FAULT.IAAS, "Failure with OSP service."),
            new FaultMap(353, FaultReport.FAULT.IAAS, "Failure with DHCP operations."),
            new FaultMap(400, FaultReport.FAULT.IAAS, "IAAS validation of Asset failed."),
            new FaultMap(401, FaultReport.FAULT.IAAS, "IAAS validation error."),
            new FaultMap(402, FaultReport.FAULT.IAAS, "IAAS validation exception during WIRI updates."),
            new FaultMap(461, FaultReport.FAULT.IAAS,  "Exception from the ODB service."),
            new FaultMap(462, FaultReport.FAULT.ODB,  "Required asset configuration is not in ODB."),
            new FaultMap(472, FaultReport.FAULT.IAAS, "Cronus agent installation failed, retriable."),
            new FaultMap(500, FaultReport.FAULT.IAAS, "Image cannot be downloaded."),
            new FaultMap(501, FaultReport.FAULT.IAAS, "Image management service failure."),
            new FaultMap(600, FaultReport.FAULT.IAAS, "Exception while scheduling a OSP job."),
            new FaultMap(601, FaultReport.FAULT.IAAS, "Exception while registering a hypervisor."),
            new FaultMap(602, FaultReport.FAULT.IAAS, "Exception during jobexecution."),
            new FaultMap(603, FaultReport.FAULT.IAAS, "Exception during jsonconversion."),
            new FaultMap(627, FaultReport.FAULT.IAAS, "Exception during the solaris pxe related file downloads."),
            // Non-Retriable OSP Exceptions
            new FaultMap(801, FaultReport.FAULT.IAAS,  "Operation exception, cannot be retried."),
            new FaultMap(802, FaultReport.FAULT.VCENTER,  "VM power cycle operations cannot be performed."),
            new FaultMap(803, FaultReport.FAULT.VCENTER,  "VM deployment failed."),
            new FaultMap(804, FaultReport.FAULT.IAAS,  "Image distribution failed."),
            new FaultMap(805, FaultReport.FAULT.IAAS, "VM decomm failed."),
            new FaultMap(831, FaultReport.FAULT.LOM,  "Decrypting password failed."),
            new FaultMap(851, FaultReport.FAULT.LOM,  "LOM listener down."),
            new FaultMap(911, FaultReport.FAULT.VCENTER, "Vcenter connection timed out."),
            new FaultMap(912, FaultReport.FAULT.IAAS,  "Camel route threw an exception."),
            new FaultMap(913, FaultReport.FAULT.IAAS,  "Duplicate pxe exists."),
            new FaultMap(914, FaultReport.FAULT.IAAS,  "Image profile validation failed."),
            new FaultMap(962, FaultReport.FAULT.IAAS,  "WIRI details are not found."),
            new FaultMap(963, FaultReport.FAULT.VCENTER,  "Hypervisor details are missing."),
            new FaultMap(964, FaultReport.FAULT.ODB,  "Unknown hypervisor such as kvm, xen were added to the system."),
            new FaultMap(999, FaultReport.FAULT.IAAS,  "Invalid arguments provided IAAS job request."),

            // Non-Retriable Exceptions
            new FaultMap(1001, FaultReport.FAULT.IAAS, "System operations failure."),
            new FaultMap(1111, FaultReport.FAULT.ODB,  "Duplicate DHCP entries for the same mac."),
            new FaultMap(1112, FaultReport.FAULT.LOM,  "Problem with the ilom connection."),
            new FaultMap(1113, FaultReport.FAULT.IAAS, "ESX server is unreachable."),
            new FaultMap(1114, FaultReport.FAULT.VCENTER, "Customization did not work from the vcenter."),
            new FaultMap(1115, FaultReport.FAULT.IAAS, "ESX server has infrastructure problems."),
            new FaultMap(1117, FaultReport.FAULT.IAAS, "Failure to PXE boot."),
            // Compute Stage Exceptions
            // https://wiki.vip.corp.ebay.com/display/CLOUD/IAAS+Exception+Handling
            new FaultMap(10001, FaultReport.FAULT.IAAS, "Request validation failed."),
            new FaultMap(20001, FaultReport.FAULT.IAAS, "Failed to create new WISB object."),
            new FaultMap(20002, FaultReport.FAULT.IAAS, "Failed to add objects to WISB."),
            new FaultMap(20003, FaultReport.FAULT.IAAS, "Failed to deploy the WISB."),
            new FaultMap(20004, FaultReport.FAULT.IAAS, "Failed to reconcile WISB."),
            new FaultMap(30001, FaultReport.FAULT.IAAS, "Failed to reserve IP by RAS."),
            new FaultMap(30002, FaultReport.FAULT.IAAS, "Cannot find subnet linked."),
            new FaultMap(30003, FaultReport.FAULT.IAAS, "Cannot find network information for resource."),
            new FaultMap(30004, FaultReport.FAULT.IAAS,  "Resource already found in ODB."),
            new FaultMap(30005, FaultReport.FAULT.IAAS, "Failed to commit reservation."),
            new FaultMap(30006, FaultReport.FAULT.IAAS, "Failed to find ip for eth0."),
            new FaultMap(30007, FaultReport.FAULT.IAAS, "RAS failed to give network information for all requested interfaces."),
            new FaultMap(40001, FaultReport.FAULT.IAAS, "Failed in hostname generation."),
            new FaultMap(50001, FaultReport.FAULT.IAAS, "Failed to create/remove DNS."),
            new FaultMap(60001, FaultReport.FAULT.IAAS, "Failed to update WIRI."),
            new FaultMap(60004, FaultReport.FAULT.IAAS, "raid not detected or raid reconfig or disk full format failed"),
            new FaultMap(70001, FaultReport.FAULT.IAAS, "OSP failed with no error code information."),
            new FaultMap(80001, FaultReport.FAULT.IAAS, "Hardware compliance issue, wisb/wiri mismatch of ODB versus actual."),

            
            
            // Non-retriable Exceptions
            new FaultMap(90001, FaultReport.FAULT.IAAS, "DNS service unreachable."),
            new FaultMap(90002, FaultReport.FAULT.IAAS, "ODB service unreachable."),
            new FaultMap(90003, FaultReport.FAULT.IAAS, "WISB service unreachable."),
            new FaultMap(90004, FaultReport.FAULT.IAAS, "LBMS service unreachable."),
            new FaultMap(90005, FaultReport.FAULT.IAAS, "OSP service unreachable."),
            new FaultMap(90006, FaultReport.FAULT.IAAS, "RAS service unreachable."),
            new FaultMap(90007, FaultReport.FAULT.IAAS, "IMS service unreachable."),
            new FaultMap(90008, FaultReport.FAULT.IAAS, "IAF service unreachable."),
            new FaultMap(90050, FaultReport.FAULT.IAAS, "Failed to get resources from RAS."),
            new FaultMap(90060, FaultReport.FAULT.IAAS, "User account has reached max limit of computes."),
            new FaultMap(90080, FaultReport.FAULT.IAAS, "ODB validation fails for input data."),
            new FaultMap(90090, FaultReport.FAULT.IAAS, "Process has retried max number of times."),
            new FaultMap(99999, FaultReport.FAULT.STRATUSERROR, "External mark unhealthy.")
    };

    public static FaultMap find(String errorCode) {
        if (StringUtils.isBlank(errorCode)) {
            return null;
        }

        for (FaultMap fault : faultMap) {
            if (fault.matches(errorCode)) {
                return fault;
            }
        }

        return null;
    }

}
