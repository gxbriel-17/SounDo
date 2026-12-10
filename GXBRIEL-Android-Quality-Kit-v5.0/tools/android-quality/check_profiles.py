"""Legacy CLI entry point; reconstructed, not byte-identical v2."""
import sys
from quality import main
if __name__ == "__main__": sys.exit(main(["profiles", *sys.argv[1:]]))
