#!/bin/bash

/usr/local/mysql/bin/mysqldump -h 127.0.0.1 -P 3336 -u reparo_orch -p reparo_orch > reparodump.sql
gzip reparodump.sql
#/usr/local/mysql/bin/mysqldump -h 127.0.0.1 -P 3306 -u reparo_orch -p reparo_orch REPARO_OPSVIEW_NODES REPARO_OPSVIEW_DEPENDENCIES > opsviewsample.sql
#/usr/local/mysql/bin/mysqldump -h 127.0.0.1 -P 3336 -u reparo_orch -p reparo_orch REPARO_OPSVIEW_NODES REPARO_OPSVIEW_DEPENDENCIES > opsviewc3.sql

