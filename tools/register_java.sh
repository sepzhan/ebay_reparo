function register() {
    REGISTER="{ \"name\": \"JDK\", \"type\": \"static\", \"versions\": { \"1.6.0_IBM_J9_SECURITY_07_11_2012\": { \"externalId\": \"$1\", \"description\": \"JDK Version 1.6.0_IBM_J9_SECURITY_07_11_2012\" } } }"

    echo $REGISTER > register.json

    echo "Registering package JDK $VERSION to $2." 
    curl -k -X POST -d \@register.json -H "content-type:application/json" $2
    echo "Package Registered"
}


# for staging
#REGSERVER="http://state.vip.lvs.qa.ebay.com:12000/state_hub/packages"
REGSERVER="https://cmpaas.vip.ebay.com/swdeploy/v2/packages"
PACKAGE="http://nxrepository.corp.ebay.com/nexus/content/repositories/cloud.releases/com/ebay/cloud/JDK/1.6.0_IBM_J9_SECURITY_07_11_2012/JDK-1.6.0_IBM_J9_SECURITY_07_11_2012.unx.cronus"
register $PACKAGE $REGSERVER
