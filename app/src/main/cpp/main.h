#ifndef VOLNA_MAIN_H
#define VOLNA_MAIN_H

#include <stddef.h>

#include "byedpi/params.h"

int parse_args(int argc, char **argv);

int init(void);

void clear_params(char *line, char **argv);

int get_default_ttl(void);

#endif
