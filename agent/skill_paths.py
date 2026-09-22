"""Map logical skill names to on-disk folder names."""

from __future__ import annotations

from collections.abc import Mapping, Sequence


def private_skill_disk_folder(logical_name: str, owner_id: str) -> str:
    """Return the host folder name for a user-private skill."""
    return f"{owner_id}_{logical_name}"


def skill_disk_folder(
    logical_name: str,
    private_skill_owners: Mapping[str, str] | None = None,
) -> str:
    """Resolve a logical skill name to its ``skills/`` folder name."""
    owner_id = (private_skill_owners or {}).get(logical_name)
    if owner_id:
        return private_skill_disk_folder(logical_name, owner_id)
    return logical_name


def logical_name_for_disk_folder(
    disk_name: str,
    logical_names: Sequence[str],
    private_skill_owners: Mapping[str, str] | None = None,
) -> str | None:
    """Return the logical skill name for a disk folder, if owned."""
    for logical_name in logical_names:
        if skill_disk_folder(logical_name, private_skill_owners) == disk_name:
            return logical_name
    return None


def skill_disk_folders(
    logical_names: Sequence[str],
    private_skill_owners: Mapping[str, str] | None = None,
) -> dict[str, str]:
    """Map logical names to disk folders (only entries that differ)."""
    owners = private_skill_owners or {}
    mapping: dict[str, str] = {}
    for name in logical_names:
        disk_name = skill_disk_folder(name, owners)
        if disk_name != name:
            mapping[name] = disk_name
    return mapping
